# Changelog

All notable changes to **MangaFlow** are documented in this file.

## [1.4.6] — 2026-12-15
### Improved
- **Detailed Red Error Card & Cross-Domain Challenge Diagnostics**: Restored the red `Unable to Load Catalog` error card in `SourceCatalogScreen` with full failure diagnostics (HTTP status code, `Server` / `cf-mitigated` headers, cookie status, and the exact failing URL) plus the `Open in Browser` button below it. Improved `NetworkHelper` diagnostic capture to also track redirected hosts.

## [1.4.5] — 2026-12-15
### Improved
- **Exact Challenge URL & Verification Diagnostics**: Added a read-only diagnostic observer in `NetworkHelper` that records the failing URL, HTTP status, `Server` / `cf-mitigated` headers, and cookie presence on 403/503 responses. `SourceCatalogScreen` now displays these diagnostics transparently and opens the exact challenged page (instead of only the homepage) in `InAppBrowserScreen` for manual user verification.
- **WebView ↔ OkHttp Session Consistency**: Explicitly aligned `InAppBrowserScreen` `WebView` `userAgentString` with `NetworkHelper.resolveDefaultWebViewUserAgent` and flushed `CookieManager` on page finish and exit.

## [1.4.4] — 2026-12-14
### Improved
- **Manual Browser Verification Flow (Kotatsu-style)**: Aligned `NetworkHelper` default User-Agent with the device's real Android WebView (`WebSettings.getDefaultUserAgent`) so session cookies acquired after manual user verification in `InAppBrowserScreen` remain valid in OkHttp requests.
- Replaced the harsh red error box on verification-gated catalogs with a clean verification prompt (`Verifikasi Diperlukan` + `Selesaikan` button) and automatic catalog reload upon returning from `InAppBrowserScreen`.

## [1.4.3] — 2026-12-14
### Fixed
- **Extension `NetworkHelper` Interceptor Compatibility**: Added named `UncaughtExceptionInterceptor` (registered first) and `UserAgentInterceptor` (registered second) in `eu.kanade.tachiyomi.network.interceptor` and `NetworkHelper.client`, resolving `IllegalStateException: UncaughtExceptionInterceptor must be present in default client` thrown by TachiyomiX 1.6 / Keiyoushi extensions when browsing catalogs.

## [1.4.2] — 2026-12-14
### Added
- **TachiyomiX 1.6 Extension Compatibility**: Upgraded extension host shims (`Source`, `CatalogueSource`, `HttpSource`, `SManga`, `SChapter`, `SMangaUpdate`) with `getMangaUpdate`, `getHomeUrl`, `memo`, and open legacy helpers so extensions targeting Mihon 0.20+ (`tachiyomix 1.6`) load and run cleanly alongside legacy 1.3–1.5 extensions.
- **TachiyomiX Index Format (JSON & Protobuf)**: `ExtensionRepoRepository` now parses TachiyomiX JSON object (`extensionList.extensions` / `extensionListUrl`) and binary Protobuf (`index.pb` / gzipped) repositories in addition to legacy `index.min.json` arrays, with automatic fallback probing.
- **TachiyomiX Manifest Metadata**: `ExtensionLoader` now reads `tachiyomix.extensionLib`, `tachiyomix.name`, and `tachiyomix.contentWarning` metadata and accepts API versions `1.3–1.6`.
### Fixed
- Surfaced repository index fetch errors after adding a repo and added an explicit empty-state with Refresh action on the Available extensions tab.

## [1.4.1] — 2026-12-14

### Fixed
- **R8 Startup Crash Fix (`ExtensionHostInjektBootstrap`, `TypeReference`, `proguard-rules.pro`, `MangaFlowApplication`):**
  - Fixed immediate startup crash on R8-minified builds (`releaseLocal` / `release`) where R8 Full Mode stripped generic `Signature` metadata from anonymous `FullTypeReference<T>` subclasses used in `ExtensionHostInjektBootstrap.register(this)`, causing `IllegalArgumentException("TypeReference must be instantiated with an actual type parameter")` during `Application.onCreate()`.
  - Added R8-safe `ClassTypeReference<T>` for host dependency registration, added `-keep class * extends uy.kohesive.injekt.api.FullTypeReference { *; }` & `-keep class * implements uy.kohesive.injekt.api.TypeReference { *; }` in `proguard-rules.pro`, and guarded `ExtensionHostInjektBootstrap.register(this)` with `runCatching`.

## [1.4.0] — 2026-12-14

### Added & Changed
- **Release Version Bump (`app/build.gradle.kts`):** Updated `versionCode` to `140` and `versionName` to `"1.4.0"` (`User-Agent: MangaFlow/1.4.0 (Android)`).
- **Mihon/Tachiyomi-Compatible Extension Host (`uy.kohesive.injekt.*` & `eu.kanade.tachiyomi.*`):**
  - Added binary-compatible host shims (`Injekt`, `NetworkHelper` with shared WebView `AndroidCookieJar`, `Requests`, `OkHttpExtensions`, `RateLimitInterceptor`, `JsoupExtensions`, `Source`, `CatalogueSource`, `SourceFactory`, `ConfigurableSource`, `UnmeteredSource`, `SManga`, `SChapter`, `Page`, `MangasPage`, `Filter`, `FilterList`, `UpdateStrategy`, `HttpSource`, and `ParsedHttpSource` including deprecated RxJava 1 `fetch*` methods) with `-Xjvm-default=all-compatibility` and full R8 `-keep` rules.
  - Added `NOTICE` with Apache-2.0 / MIT attribution for Mihon/Tachiyomi `extensions-lib` and Kohesive `Injekt`.
- **External Extension Repositories & Trust-Gated Loader (`ExtensionManager`, `ExtensionLoader`, `ExtensionTrustStore`, `ExtensionRepoRepository`, `ExtensionApkInstaller`):**
  - Neutral by default: zero third-party repository URLs bundled in APK. Users manage their own HTTPS `index.min.json` repositories (`filesDir/extension_repos.json`).
  - Explicit SHA-256 certificate trust approval (`ExtensionTrustStore`, excluded from cloud backup/transfer) required before `ChildFirstPathClassLoader` loads any APK bytecode; trust automatically revokes if signing key changes on update.
  - Added `ExtensionConnectorAdapter` with `catch (Throwable)` isolation, IO timeout, automatic disable after 3 consecutive failures, Cloudflare internal-browser guidance, and Coil `RemoteSourceImageFetcher` integration via `source.client.newCall(source.imageRequest(page))`.
  - Added `ExtensionApkInstaller` with ≤ 32 MiB download cap, `getPackageArchiveInfo` pre-install verification, `PackageInstaller` session API (+ scoped `FileProvider` fallback), and uninstall support.
- **Extensions UI (`ExtensionsScreen`, `ExtensionsViewModel`, `ExtensionsRoute`):**
  - Added Installed / Available tabs, Trust Warning Dialog (displaying SHA-256 fingerprint & same-process security warning), Manage Repositories dialog, language filter chips, NSFW visibility toggle (default OFF), global Safe Mode toggle, entry points in `SourceManagerScreen` & `SettingsScreen`, and `supportsLatest` tab support in `SourceCatalogViewModel`.

### Verification
- `43` test suites, `174/174` unit & Compose UI tests passed (`0` failures), `:app:lintDebug` `0` errors, R8 DEX check verified `24/24` shim classes preserved in `releaseLocal` and `release` APKs.

## [1.3.0] — 2026-12-02

### Added & Changed
- **Release Version Bump (`app/build.gradle.kts`):** Updated `versionCode` to `130` and `versionName` to `"1.3.0"` (`User-Agent: MangaFlow/1.3.0 (Android)`).
- **Native Local PDF Pipeline (`PdfDocumentHelper`, `PdfPageFetcher`, `SafLocalImportRepository`, `ThumbnailGenerator`, `LocalChapterPageLoader`):**
  - Added `SupportedLocalFileType.PDF`, `ChapterSourceFormat.PDF`, `ReaderPageSource.PdfPage`, `%PDF-` binary sniffing, seekable FD + bounded LRU cache fallback (`cacheDir/pdf_cache/`), mid-range memory limits (`<= 1440 px`, `<= 4096 px`, `<= 4.5 MP`), page-0 WebP covers, folder/watched-folder `.pdf` sync, and MIME/magic-header fallback for extensionless SAF documents.
  - Updated document picker (`importDocuments` & UI copy) to accept **CBZ / ZIP / PDF** while directing standalone images to folder import (preserving `IMAGE_FOLDER` and legacy `SINGLE_IMAGE` playback).
- **Kotatsu-Style Source Catalog (`SourceCatalogScreen`, `SourceCatalogViewModel`, `SourceCatalogRoute`):**
  - Added per-source main catalog screen with Popular/Latest cover grid, in-source search, infinite scroll, quick-add `+`, 1-tap detail caching, browser fallback on auth/block, and entry points from `SourceManagerScreen` and `SearchScreen` ("Browse Sources" strip).
  - Added `MangaDao.purgeStaleBrowseCache` startup cleanup for unreferenced `in_library = 0` entries older than 7 days.
- **Base Source Bootstrap, Rate Limiter & Quick Setup (`DefaultSourceBootstrapper`, `SourceRateLimiter`, `SourceManagerScreen`):**
  - Pre-seeded **MangaDex (Official API v5)** once on first install (persisting seed flag strictly after success); added `SourceRateLimiter` (`250 ms` min interval) and `SourceBrowseSort` (`POPULAR`/`LATEST`).
  - Added Quick Setup 1-Tap strip, `FlowRow` connector chips, inline setup guide, auto-slug `Source ID`, collapsible *Advanced Settings (Optional)*, bottom navigation/IME insets, and updated default `HtmlSelectorConfig.searchUrlTemplate` to `"{baseUrl}/search?q={query}"` + `browseUrlTemplate = "{baseUrl}"`.
- **Kotatsu-Style Transitions (`NavigationTransitions`, `KotatsuTabTransitionHost`):**
  - Replaced 700 ms default cross-fade with directional 180–240 ms transitions, brief ~180 ms tab switch loading, and `contentKey = { it::class }` across screen `AnimatedContent` blocks to prevent flicker and scroll resets.
- **Webtoon 1-Tap Preset (`ReaderScreen`, `SettingsScreen`):**
  - Added 1-tap **`Webtoon`** preset chip (`VERTICAL_SCROLL + webtoonGapless = true + FIT_WIDTH`) without adding duplicate `ReaderMode` enums.

### Fixed
- **Reader `Single Page`, Webtoon Anti-Crop & Center-Tap HUD Stability (`ReaderScreen`):**
  - Removed `isHudVisible` dependency from `LazyColumn` and `HorizontalPager` `contentPadding` and stabilized Android P+ `layoutInDisplayCutoutMode` (`SHORT_EDGES`) so center-tapping to toggle the HUD never jumps images vertically.
  - Made `Single Page` and `Double Page` real-image views frameless (no `Card` clipping), centered normal pages in `FIT_WIDTH` via `BoxWithConstraints` without remounting `SubcomposeAsyncImage`, forwarded `pageAspectRatios` to `HorizontalPager`, and fixed the `LaunchedEffect` race that reset `currentPage` to Page 1 when switching from `Webtoon`/`Vertical`/`Double Page` to `Single Page`.
- **Local PDF Metadata & Refresh Integrity (`ComicInfoMetadataParser`, `DefaultMangaSourceEngine`):**
  - Stripped `.pdf` extensions cleanly in `ComicInfoMetadataParser.inferFromDisplayName` and preserved `ChapterSourceFormat` (`PDF`, `IMAGE_FOLDER`, `SINGLE_IMAGE`, `CBZ`) when refreshing `SourceKind.LOCAL` manga.

## [1.2.0] — 2026-12-02

### Added & Changed
- **Release Version Bump (`app/build.gradle.kts`):** Updated `versionCode` to `120` and `versionName` to `"1.2.0"`. Clarified that `releaseLocal` is strictly for local debug-signed testing while public distribution uses keystore-signed `:app:assembleRelease`.
- **Database Migrations (`MangaFlowDatabase` v3–v5):** Added `MIGRATION_2_3`, `MIGRATION_3_4`, and `MIGRATION_4_5` (`watched_folders`, `downloads.attempt_count`, and per-source columns `connector_type`, `allow_local_cleartext_http`, `timeout_millis`, `max_page_size`, `is_archived`, `connector_config_json`, `use_webview_cookies`).
- **Multi-Source Web Connectors & Local Network Support (Phases 10–11, 15 & Part A):**
  - Added `MangaDexSourceConnector`, `OpdsCatalogSourceConnector`, `CustomJsonMappingConnector`, and `HtmlSelectorSourceConnector`, plus AES-GCM `SourceCredentialStore`, `UrlSecurityPolicy`, and `InAppBrowserScreen`.
  - Allowed opt-in cleartext HTTP & same-origin auth/cookies for self-hosted LAN servers (Komga, Kavita, LANraragi) via `network_security_config.xml` and `UrlSecurityPolicy`.
- **Reader, Downloads & Library Power Tools (Phases 12–14 & Part B):**
  - Added `ChapterDownloadWorker`, O(1) `CbzRandomAccess`, brightness dimmer, volume-key turning, cover spread offset, multi-select library batch actions, chapter filters, and reading history cleanup.
- **Legal & Project Documentation (Part C):**
  - Added root [`LICENSE`](LICENSE) (Apache-2.0), [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md), and [`DISCLAIMER.md`](DISCLAIMER.md), plus in-app disclaimer text in `settings_about_body`.
  - Updated `README.md`, `RELEASE_NOTES.md`, `ARCHITECTURE.md`, `DEVELOPMENT_LOG.md`, `FINAL_TEST_REPORT.md`, and `CHANGELOG.md` to `v1.2.0` (`DB v5`).

### Fixed
- **Source Manager Form & Persistence (Part A — Items 1–4):** Reset connector presets, `sourceId`, `baseUrl`, and `useWebViewCookies` on chip switch; rejected invalid JSON configs instead of falling back silently via `fromJsonOrDefault()`; prevented duplicate `sourceId` overwrites; fixed async save dialog completion (`SaveSourceState`); wrapped credential store calls in `runCatching`; and synchronized `connectorConfigJson` / `useWebViewCookies` consistently across `DefaultMangaSourceEngine`.
- **Webtoon Rendering & Image Loading (Part B — Items 6–9):** Widened webtoon aspect ratio clamp (`0.02f..10f`) and cached session `pageAspectRatios`; bounded decode sizes (`<= 4096 px`, `ORIGINAL` `2048x4096`) with `allowHardware(false)`; enabled cross-subdomain CDN `Referer` propagation (`isSameSiteOrRelatedHost`) and streaming disk downloads (`downloadToStream`); preserved vertical scroll while zoomed (`dispatchRawDelta`); throttled/deduplicated scroll progress writes; and eliminated dummy-page flash via `UiLoadState.Loading`.
- **HTML Scraping, Anti-Bot Detection & Rate Limits (Part B — Items 10–11):** Expanded default `pageImageAttr` lazy-load attributes (`data-src|data-lazy-src|data-original|data-url|src`); surfaced CSS selector syntax errors instead of swallowing them; avoided HTTP `200` anti-bot false positives; and handled HTTP `429` + `Retry-After` as `SourceError.RateLimited`.
- **Background Sync Worker & In-App Browser (Part C — Items 12–13):** Attached honest `User-Agent: MangaFlow/1.2.0 (Android)` in `SourceHttpTransport`; updated `LibraryUpdateWorker` to skip archived/disabled/unregistered sources, pace remote fetches (`500 ms`), cap batches (`30` items), trip per-source circuit breakers on `Unauthorized`/`AccessBlocked`/`RateLimited`, and emit notifications/output keys; disabled third-party cookies in `InAppBrowserScreen` and hid the bottom navigation bar on `InAppBrowserRoute`.

## [1.0.0] — 2026-11-28

### Added & Hardened
- **Production Release Build (`versionName = "1.0.0"`, `versionCode = 100`):** Configured environment/Gradle-property keystore signing (`MANGAFLOW_KEYSTORE_*`), R8 code shrinking + resource shrinking (`app-release-unsigned.apk` `2.0 MB` alongside `app-debug.apk` `19 MB`), and hardened `proguard-rules.pro` for Room entities/projections/enums, Kotlinx Serialization routes/DTOs/backups, and Coil custom components.
- **16-Point Application Audit & Concurrency Hardening:**
  - Excluded `downloads/` alongside `thumbnails/` in `backup_rules.xml` and `data_extraction_rules.xml`.
  - Updated `PersistentUserPreferencesRepository` to apply synchronous `StateFlow` mutations prior to mutex-serialized disk writes for zero-latency UI updates under heavy I/O load.
- **Final QA & Responsive Viewport Test Suite (`Phase9FinalQaAuditTest`):** Added 120-manga / 360-chapter scale + statistics + full backup/restore stress test, cold app restart end-to-end persistence test, and compact (`360x640`) + wide tablet (`840x600`) viewport Compose UI tests (**66/66** total tests passing, `0` lint issues).
- **Release Documentation:** Added `FINAL_TEST_REPORT.md`, `RELEASE_NOTES.md`, and `phase9_checklist.md`.

## [0.8.0-phase8] — 2026-11-28

### Added
- **Offline Chapter Downloads & Storage Management (`SourceHttpTransport`, `OfflineDownloadManager`, `DefaultOfflineDownloadManager`, `DownloadsScreen`, `DownloadsViewModel`, `MangaDetailScreen`):**
  - Added binary byte fetching (`getBytes(...)`) to `SourceHttpTransport` and `UrlConnectionSourceHttpTransport` handling `http://`, `https://`, and local `file://` URIs.
  - Implemented `DefaultOfflineDownloadManager` storing pages under `filesDir/downloads/manga_${mangaId}/chapter_${chapterId}/page_0001.<ext>` with duplicate download prevention (`QUEUED`/`DOWNLOADING`/`COMPLETED`), Room `DownloadRepository` progress tracking, page-preserving `pauseDownload`/`resumeDownload`, partial-directory `cancelDownload` cleanup, `retryDownload`, `deleteDownloadedChapter`, `StorageUsageSummary` calculation, `clearThumbnailCache()`, and confirmed `deleteAllDownloads()`.
  - Integrated per-chapter download state/progress and actions (`detail_chapter_download_${chapter.id}`) on `MangaDetailScreen` and created `DownloadsScreen` (`DownloadsRoute`) accessible from `SettingsScreen`, `HomeScreen`, and `LibraryScreen`.
- **Offline-First Reader Integration (`LocalChapterPageLoader`, `ReaderViewModel`):**
  - Checks `DownloadRepository.getDownloadForChapter(chapterId)` before hitting remote `MangaSourceEngine` calls so downloaded chapters stream local `file://` pages in `NaturalOrderComparator` order even when the network or source is unavailable.
- **Persistent User Preferences & Non-Destructive Backup/Restore (`PersistentUserPreferencesRepository`, `BackupRestoreRepository`, `DefaultBackupRestoreRepository`, `SettingsViewModel`, `SettingsScreen`):**
  - Replaced in-memory runtime preference defaults with atomic JSON file persistence (`user_preferences.json`) for `ThemeMode` and `ReaderPreferences` while keeping `InMemoryThemePreferencesRepository` available for unit tests.
  - Implemented schema-validated `MangaFlowBackupPayload` (`schemaVersion = 1`, `appName = "MangaFlow"`) export/import via SAF `CreateDocument` and `OpenDocument` with preview/confirmation dialog and transactional `NON_DESTRUCTIVE_MERGE`.
- **Reading & Collection Statistics (`StatisticsModels`, `StatisticsViewModel`, `StatisticsScreen`, `HomeScreen`):**
  - Added real-time statistics computation (library totals, completion %, `ReadingStatus` counts, source distribution, 7-day reading activity, recent history, offline storage metrics), `HomeScreen` Activity & Offline summary card (`home_open_statistics_button`), and `StatisticsScreen` (`StatisticsRoute`).
- **Phase 8 Test Suite (`Phase8DownloadsBackupStatsTest`):** Added 8 comprehensive unit, Room persistence, offline reader, non-destructive backup merge, schema-mismatch rejection, statistics, and Robolectric Compose UI tests (`62/62` total tests passing, `0` lint issues).

## [0.7.0-phase7] — 2026-11-28

### Added
- **Persistent Search History (`SearchHistoryRepository`, `FileSearchHistoryRepository`, `AppContainer`):** Implemented atomic JSON file-backed search history persisting trimmed, case-insensitive deduplicated queries across app restarts (`observeRecentQueries`, `recordQuery`, `removeQuery`, `clearHistory`).
- **Unified Multi-Source Search, Filters, Sorting & Library Addition (`SearchViewModel`, `SearchScreen`, `LibraryModels`, `MangaDetailViewModel`, `MangaDetailScreen`):**
  - Added instant Room local filtering combined with live search across enabled `AUTHORIZED_REMOTE` connectors, per-source non-fatal error warnings, `Catalog Results` section with one-tap `"Add to Library"` / `"In Library"` actions, and remote detail inspection (`addToLibrary = false`) paired with `"Add to Library"` / `"In Library"` toggling on `MangaDetailScreen`.
  - Added `Recent Searches` chips (with delete & `"Clear History"`), practical title/author/category suggestions, Source filter chips, Category filter chips, `StatusFilterChipRow`, and deterministic `LibrarySortOption` sorting (`TITLE`, `LAST_READ`, `DATE_ADDED`, `UNREAD_COUNT`, `PROGRESS_DESC`).
  - Propagated `sourceName`, `inLibrary`, `dateAddedMillis`, and `lastReadAtMillis` from Room projections into `MangaItem`.
- **Custom Category Management (`LibraryViewModel`, `LibraryScreen`, `MangaDetailViewModel`, `MangaDetailScreen`):** Added category creation/deletion dialogs, category filter chips in `LibraryScreen`, and category assignment/creation dialogs in `MangaDetailScreen`.
- **Source Manager (`SourceManagerScreen`, `SourceManagerViewModel`, `SourceManagerRoute`, `SettingsScreen`):** Added full Source Manager screen reachable from `SearchScreen` and `SettingsScreen`, showing source metadata, enable/disable switches, live availability badges & status probes, refresh-all, and an `"Add Authorized JSON Source"` dialog.
- **Phase 7 Test Suite (`Phase7SearchAndSourceManagerTest`):** Added 6 unit, Room, and Robolectric Compose UI tests covering local/remote search, adding remote hits into the unified library, source & category filtering, category management, all sort options, persistent search history across restarts, disabled-source exclusion, and `SearchScreen -> SourceManagerScreen` navigation (`54/54` total tests passing, `0` lint issues).

## [0.6.0-phase6] — 2026-11-27

### Added
- **Domain Source Architecture (`domain/source/`):** Added pure domain models (`SourceMetadata`, `SourceMangaIdentity`, `SourceConfiguration`, `SourceHealthState`, `SourceAvailabilityStatus`, typed `SourceError` + `SourceErrorException`, `SourceSearchQuery`, `CatalogMangaSummary`, `CatalogMangaDetails`, `CatalogChapter`, `CatalogPage`, `CatalogSearchPage`, `SourceCatalogEntry`, `CachedSourceManga`, `SourceSearchOutcome`) and `MangaSourceConnector` / `MangaSourceEngine` interfaces completely separated from wire DTOs and Room entities.
- **Injectable HTTP Transport & Strict JSON DTO Validation (`data/source/network/`, `data/source/dto/`, `data/source/mapper/`):** Added `SourceHttpTransport` + `UrlConnectionSourceHttpTransport` (`HttpURLConnection`, explicit timeouts, coroutine `withTimeout`), `@Serializable` JSON catalog DTOs (`JsonCatalogResponseDto`, `JsonMangaDto`, `JsonChapterListResponseDto`, `JsonChapterDto`, `JsonPageListDto`, `JsonHealthDto`), and strict `SourceDtoMappers` rejecting malformed or incomplete responses with `SourceError.InvalidPayload`.
- **Built-in Local & Authorized JSON Catalog Connectors (`data/source/connector/`):**
  - Implemented `LocalMangaSourceConnector` (`LOCAL`) exposing locally imported manga, chapters, and pages through the unified connector interface.
  - Implemented `AuthorizedJsonSourceConnector` (`AUTHORIZED_REMOTE`) strictly for explicitly permitted JSON catalog endpoints (no unauthorized web/HTML scraping, DRM circumvention, or auth bypass).
- **Thread-Safe Source Engine & Reader Integration (`DefaultMangaSourceEngine`, `AppContainer`, `LocalChapterPageLoader`, `ReaderViewModel`):** Implemented connector registration/sync into Room `manga_sources`, per-source configuration & disabled-source guards, non-destructive multi-source Room caching under `(sourceId, sourceMangaKey)`, and `ReaderPageSource.DirectUri` resolution for remote chapters inside `ReaderViewModel`.
- **Phase 6 Test Suite (`Phase6SourceEngineTest`):** Added 6 unit + Room integration tests verifying connector registration/unregistration, full authorized catalog-to-reader workflow, `LOCAL` connector pipeline, timeouts/network/HTTP/disabled error mapping, invalid JSON resilience, and complete multi-source isolation across `LOCAL`, `OPEN_COMICS_EN`, and `OPEN_COMICS_ID` (`48/48` total tests passing, `0` lint issues).

## [0.5.0-phase5] — 2026-11-27

### Added
- **ZIP Archive Support & Restart Persistence (`FileFormatValidator`, `ComicInfoMetadataParser`, `SafLocalImportRepository`, `LibraryScreen`):** Added full `.zip` manga archive import alongside `.cbz` (tagging imported archives `"ZIP"` vs `"CBZ"`, accepting `.zip` inside `OpenMultipleDocuments` and `OpenDocumentTree` folder trees, and stripping `.zip` in filename inference), plus file-backed Room restart persistence tests in `LocalImportIntegrationTest`.
- **Reader Engine Viewport & Gesture Controls (`ReaderScreen`, `ReaderScaleType`):**
  - Restored exact `LazyColumn` vertical scroll position (`firstVisibleItemIndex` + `firstVisibleItemScrollOffset`) and persisted ongoing scroll offsets to Room.
  - Upgraded `HORIZONTAL_PAGER` and `DOUBLE_PAGE` modes to Jetpack Compose `HorizontalPager` with RTL (`reverseLayout`) / LTR direction toggling, bidirectional slider/button sync, and left/center/right tap zones.
  - Added pinch-to-zoom (`1f..4f`), pan clamping, double-tap zoom (`1f` <-> `2.25f`) with `reader_reset_zoom_button`, `Fit screen` / `Fit width` (`ReaderScaleType`) scaling toggle, and fullscreen immersive mode using `WindowCompat.getInsetsController`.
- **Chapter Navigation, Image Resilience & Coil Pipeline (`ReaderViewModel`, `MangaFlowNavHost`, `CbzPageFetcher`):**
  - Added `previousChapterId` / `nextChapterId` resolution and HUD `Prev Ch` / `Next Ch` buttons with `replaceCurrent = true` back-stack transitions, plus automatic `PLAN_TO_READ` -> `READING` status promotion when reading begins.
  - Registered `DirectPageUriMapper` in `MangaFlowApplication`, added bounded `(1080, 1600)` `Precision.INEXACT` adjacent-page preloading, and switched `ReaderPageSheet` to `SubcomposeAsyncImage` with inline loading, error state (`reader_page_error_$pageNumber`), and manual retry (`reader_page_retry_$pageNumber`).
- **Phase 5 Test Suite:** Extended `LocalImportIntegrationTest` (`6/6`) and added `Phase5ReaderEngineTest` + `Phase5ReaderErrorStateTest` (`4/4`) (`42/42` total tests passing, `0` lint issues).

## [0.4.0-phase4] — 2026-11-27

### Added
- **SAF Local Import (`SafLocalImportRepository`, `SafDocumentScanner`):** Implemented Android Storage Access Framework import via `OpenMultipleDocuments` and `OpenDocumentTree` with persistable read URI permissions (`takePersistableUriPermission`), supporting `.cbz` archives, `.jpg`/`.jpeg`/`.png`/`.webp` images, flat image folders, and multi-chapter series folders.
- **Format Validation & Natural Sorting (`FileFormatValidator`, `NaturalOrderComparator`):** Added binary magic-byte header verification (`ZIP`, `JPEG`, `PNG`, `RIFF/WEBP`), OS junk entry filtering (`__MACOSX`, `.DS_Store`, `Thumbs.db`), zip-slip path rejection, and natural alphanumeric page/chapter ordering.
- **Metadata Extraction & Thumbnail Generation (`ComicInfoMetadataParser`, `CbzArchiveInspector`, `ThumbnailGenerator`):** Added hardened `ComicInfo.xml` metadata extraction (`Series`, `Title`, `Number`, `Writer`, `Summary`, `Genre` -> Room categories), filename fallback heuristics, and downsampled WebP cover thumbnail generation under `filesDir/thumbnails/`.
- **Real Local Page Rendering (`CbzPageFetcher`, `LocalChapterPageLoader`, `MangaCoverArt`, `ReaderScreen`):** Configured `MangaFlowApplication` with a custom Coil `ImageLoader` streaming `.cbz` archive entries on demand and rendering real cover thumbnails and chapter pages across `LibraryScreen`, `MangaDetailScreen`, `HistoryScreen`, and `ReaderScreen`.
- **Phase 4 Test Suite:** Added `FileFormatAndMetadataUnitTest`, `LocalImportIntegrationTest`, and `Phase4EndToEndUiTest` (`36/36` total tests passing, `0` lint issues).

## [0.3.0-phase3] — 2026-11-27

### Added
- **Room `2.6.1` & KSP `2.0.21-1.0.28` Persistence Stack:** Configured Room Gradle plugin with versioned schema export (`app/schemas/`) and explicit non-destructive `DatabaseMigrations` (`MIGRATION_1_2`).
- **Multi-Source Database Entities (7 Tables):**
  - `MangaSourceEntity` (`manga_sources`, pre-seeded built-in `LOCAL` source + future authorized source registry)
  - `MangaEntity` (`manga`, surrogate `id` + composite `UNIQUE(source_id, source_manga_key)`, `in_library`, `reading_status`, `is_favorite`)
  - `ChapterEntity` (`chapters`, composite `UNIQUE(manga_id, source_chapter_key)`, fractional `chapter_number`)
  - `ReadingProgressEntity` (`reading_progress`, `UNIQUE(chapter_id)`, `current_page`, `total_pages`, `scroll_offset`, `is_completed`, `last_read_at`)
  - `CategoryEntity` (`categories`) & `MangaCategoryCrossRef` (`manga_categories` junction table)
  - `DownloadEntity` (`downloads`, foundational offline download queue table)
- **DAOs, Projections & Mappers:** Implemented `MangaSourceDao`, `MangaDao`, `ChapterDao`, `ReadingProgressDao`, `CategoryDao`, `DownloadDao`, N+1-free SQL summary projections (`DatabaseProjections.kt`), and `DatabaseMappers.kt`.
- **Domain Repository Contracts & Implementations:** Added `MangaSourceRepository`, `MangaRepository`, `ChapterRepository`, `ReadingProgressRepository`, `CategoryRepository`, and `DownloadRepository` with `Room*Repository` implementations wired into `AppContainer`.
- **Reactive Feature ViewModels:** Added `HomeViewModel`, `LibraryViewModel`, `SearchViewModel`, `HistoryViewModel`, `MangaDetailViewModel`, and `ReaderViewModel` integrated into `AppViewModelProvider` and `MangaFlowNavHost`.
- **Database, Migration & Integration Test Suite:** Added `MangaFlowDatabaseTest`, `DatabasePersistenceAndMigrationTest`, and `Phase3ViewModelIntegrationTest` (`28/28` total tests passing).

## [0.2.0-phase2] — 2026-11-27

### Added
- **Reusable Material 3 Design System Components:** `MangaCoverArt`, `MangaGridCard`, `MangaListRowCard`, `ContinueReadingHeroCard`, `ReadingProgressBar`, `ReadingStatusBadge`, `LoadingStateView`, `EmptyStateView`, `ErrorStateView`, `SectionHeader`, `StatusFilterChipRow`, and `CollectionStatsRow`.
- **Polished Phase 2 Screens:** Upgraded `HomeScreen`, `LibraryScreen`, `SearchScreen`, `HistoryScreen`, `MangaDetailScreen`, `ReaderScreen`, and `SettingsScreen` with responsive layouts and 11 Robolectric Compose UI & Skia screenshot tests.

## [0.1.0-phase1] — 2026-11-27

### Added
- Initialized Kotlin `2.0.21` + Gradle `8.8` + AGP `8.5.2` Android project (`com.mangaflow.app`, `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`), constructor DI, `MangaFlowTheme`, and type-safe Navigation Compose.
