# MangaFlow v1.2.0 — Final Test & Application Audit Report

**Project:** MangaFlow (`com.mangaflow.app`)  
**Version:** `1.2.0` (`versionCode = 120`)  
**Target / Min SDK:** `targetSdk = 35` (Android 15), `compileSdk = 35`, `minSdk = 26` (Android 8.0)  
**Audit Date:** 2026-12-02  

---

## 1. Complete Application Audit (`v1.2.0` — Phase 0–15 + Stabilization Parts A–C)

| # | Audit Area | Status | Verification Details |
| :--- | :--- | :--- | :--- |
| 1 | **Application Architecture** | PASS | Strict 4-layer MVVM + Repository separation (`presentation/`, `domain/`, `data/`, `core/`) with constructor-based DI (`AppContainer`, `DefaultAppContainer`, `AppViewModelProvider`) and zero Room/DTO leaks into `domain/`. |
| 2 | **Database Migrations (v1 -> v5)** | PASS | `MangaFlowDatabase` (`SCHEMA_VERSION = 5`, 8 tables including `watched_folders`) exports versioned JSON schemas (`app/schemas/`), registers explicit `MIGRATION_1_2` through `MIGRATION_4_5`, forbids `fallbackToDestructiveMigration()`, and passes SQLite migration tests. |
| 3 | **Repository Implementations** | PASS | All Room repositories, `SafLocalImportRepository`, `FileSearchHistoryRepository`, `PersistentUserPreferencesRepository`, `DefaultOfflineDownloadManager`, `DefaultBackupRestoreRepository`, and `DefaultMangaSourceEngine` execute disk/DB/network I/O on `DispatcherProvider.io` with non-destructive upserts. |
| 4 | **ViewModel & Form Safety** | PASS | Lifecycle-safe `StateFlow` / `Flow<UiLoadState<T>>` streams across ViewModels; `SourceManagerViewModel` surfaces explicit `SaveSourceState` async completion, rejects duplicate active `sourceId`s, and protects `SourceCredentialStore` updates with `runCatching`. |
| 5 | **Navigation** | PASS | Type-safe `@Serializable` Navigation Compose routes across top-level tabs and secondary screens (`History`, `SourceManager`, `Downloads`, `Statistics`, `MangaDetail`, `Reader`, `InAppBrowser`); bottom navigation bar hides cleanly on all fullscreen routes including `InAppBrowserRoute`. |
| 6 | **Local Import & Watched Folders** | PASS | Android SAF (`OpenMultipleDocuments` & `OpenDocumentTree`) with persistable permissions, `.cbz`/`.zip`/image/series directory import, incremental `syncWatchedFolder`, magic-byte validation, zip-slip defense, and `ComicInfo.xml` parsing. |
| 7 | **Reader Engine & Webtoon Support** | PASS | `LazyColumn` vertical webtoon rendering with `0.02f..10f` aspect ratio bounds and session aspect-ratio caching, capped decode bounds (`<= 4096 px`), `allowHardware(false)`, zoomed vertical scroll overflow, throttled progress saves, `Loading` state instead of dummy 24-page flash, `HorizontalPager` LTR/RTL, double-page cover offset, dimmer, and volume-key navigation. |
| 8 | **Modular Source Engine & Security** | PASS | `LocalMangaSourceConnector`, `MangaDexSourceConnector`, `OpdsCatalogSourceConnector`, `AuthorizedJsonSourceConnector`, `CustomJsonMappingConnector`, and `HtmlSelectorSourceConnector` with strict JSON & CSS selector validation, AES-GCM credential encryption, SSRF/redirect defense, opt-in LAN HTTP auth/cookie support, subdomain CDN `Referer` inheritance, extended lazy-load attrs, non-false-positive HTTP 200 anti-bot filtering, and HTTP 429 `SourceError.RateLimited` (`Retry-After`). |
| 9 | **In-App Browser & Cookie Bridge** | PASS | Visible `WebView` with JS/zoom enabled, `file://`/`content://`/intent schemes blocked, third-party cookies disabled (`setAcceptThirdPartyCookies(..., false)`), and strict origin-scoped WebView cookie bridge. |
| 10 | **Offline Downloads & Workers** | PASS | Background `WorkManager` download queue (`DefaultOfflineDownloadManager`) + `LibraryUpdateWorker` sending `User-Agent: MangaFlow/1.2.0 (Android)`, skipping archived/disabled sources, pacing requests with per-run limits, circuit-breaking failing sources, and surfacing auth/block/rate-limit notifications/errors. |
| 11 | **Backup, Restore & Privacy** | PASS | Schema-validated JSON export/import (`NON_DESTRUCTIVE_MERGE`), excluding API credentials and browser cookies; `backup_rules.xml` & `data_extraction_rules.xml` exclude sensitive/cache files; full `LICENSE`, `PRIVACY_POLICY.md`, and `DISCLAIMER.md` provided. |
| 12 | **Memory & Streaming** | PASS | Coil `MemoryCache` capped at `20%`, `allowHardware(false)`, direct bounded streaming into Coil `DiskCache` (`downloadToStream`), O(1) CBZ central-directory random access, and verified under 120-manga / 360-chapter scale tests. |
| 13 | **Release Signing & Lint** | PASS | Keystore-signed `release` variant (`isMinifyEnabled = true`, `isShrinkResources = true`); `releaseLocal` clearly restricted to local dev sideload testing; `:app:lintDebug` passes with `0` errors (`1` intentional `InsecureBaseConfiguration` warning on `network_security_config.xml` guarded in Kotlin by `UrlSecurityPolicy`). |

---

## 2. Build, Test & Static Analysis Summary (`v1.2.0`)

Executed from repository root:

```bash
./gradlew :app:testDebugUnitTest --no-daemon
./gradlew :app:lintDebug --no-daemon
./gradlew :app:assembleDebug :app:assembleRelease --no-daemon
```

- **Unit, Room SQLite, Migration, Worker & Robolectric Compose UI Tests (`:app:testDebugUnitTest`):** `BUILD SUCCESSFUL` — **141 / 141 tests passed** across **37 test suites** (`0` failures, `0` errors, `0` skipped)
- **Android Lint (`:app:lintDebug`):** `BUILD SUCCESSFUL` — **`0` errors**, `1` intentional warning (`InsecureBaseConfiguration` in `network_security_config.xml` allowing opt-in RFC1918 LAN HTTP while `UrlSecurityPolicy` strictly enforces HTTPS for public origins)
- **Debug Build (`:app:assembleDebug`):** `BUILD SUCCESSFUL`
- **Release Build (`:app:assembleRelease` with R8 Minification & Resource Shrinking):** `BUILD SUCCESSFUL`

---

## 3. Verified APK Artifacts (`aapt2 dump badging`)

| Artifact | Path | Exact Size | SHA-256 | Version Name | Version Code | SDK (`min`/`target`/`compile`) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Debug APK** | `app/build/outputs/apk/debug/app-debug.apk` | `20,198,345` bytes (`19.3 MiB`) | `e11877698411c81ff55047e83ac2fc8180a7dcd1175434d00ee0830e185cf584` | `1.2.0` | `120` | `26` / `35` / `35` |
| **Release APK** | `app/build/outputs/apk/release/app-release-unsigned.apk` | `2,515,843` bytes (`2.4 MiB`) | `9999a0fbe5b6f41f097fb6a8e61e9ee94bfa41aef616a994879a7eb03066228f` | `1.2.0` | `120` | `26` / `35` / `35` |

> **Note on Release Signing:** `app/build.gradle.kts` signs `app-release.apk` automatically when `MANGAFLOW_KEYSTORE_PATH`, `MANGAFLOW_KEYSTORE_PASSWORD`, `MANGAFLOW_KEYSTORE_ALIAS`, and `MANGAFLOW_KEY_PASSWORD` (or `keystore.properties`) are configured. Without external keystore secrets in this VM, `assembleRelease` outputs `app-release-unsigned.apk`. Public releases must always be signed with a private release keystore rather than distributing debug-signed `releaseLocal`.

---

## 4. Complete Test Suite Matrix (37 Test Suites — 141 / 141 Passing)

| Test Suite | Passed | Scope Verified |
| :--- | :---: | :--- |
| `MangaFlowActivityLaunchTest` | `4 / 4` | `MainActivity` DI startup, bottom bar tab switching, instant `DARK`/`LIGHT`/`SYSTEM` theme switching, secondary `History` back-stack behavior |
| `MangaFlowSecondaryRoutesTest` | `1 / 1` | Type-safe `MangaDetailRoute` & `ReaderRoute` showcase routing and bottom bar visibility |
| `MainViewModelTest` | `3 / 3` | Theme & reader preference state transitions |
| `Phase2UiFoundationTest` | `11 / 11` | Loading/Empty/Populated/Error UI states + native Skia rendering across core screens |
| `MangaFlowDatabaseTest` | `6 / 6` | `LOCAL` source seeding & `ON DELETE RESTRICT`, source-scoped uniqueness, fractional chapters, reading progress, categories, download queue |
| `DatabasePersistenceAndMigrationTest` | `4 / 4` | File-backed persistence across restart + genuine migrations (`MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_4_5`) |
| `Phase3ViewModelIntegrationTest` | `1 / 1` | Reactive `Home`, `Library`, `Detail`, `Reader`, and `History` Room ViewModel integration |
| `FileFormatAndMetadataUnitTest` | `3 / 3` | `NaturalOrderComparator`, binary magic-byte header validation, `ComicInfo.xml` & malformed XML fallback |
| `LocalImportIntegrationTest` | `6 / 6` | `.cbz`/`.zip` import + `CbzPageFetcher` streaming, multi-chapter folders, standalone images, corrupted resilience, Room restart persistence |
| `Phase4EndToEndUiTest` | `1 / 1` | End-to-end SAF `.cbz` import -> `LibraryScreen` -> `MangaDetailScreen` -> `ReaderScreen` |
| `Phase5ReaderEngineTest` | `3 / 3` | `HorizontalPager` (RTL/LTR) & `VERTICAL_SCROLL` `scrollOffset` restore across restarts, zoom/reset, fullscreen, chapter switching |
| `Phase5ReaderErrorStateTest` | `1 / 1` | Per-page load error card (`reader_page_error_1`) & retry control |
| `Phase6SourceEngineTest` | `6 / 6` | Connector registration, authorized JSON catalog -> Room -> Reader flow, error mapping, multi-source isolation |
| `Phase7SearchAndSourceManagerUnitTest` | `5 / 5` | Local & remote search, add-to-library, filters, sorting, search history, disabled source exclusion |
| `Phase7SearchAndSourceManagerUiTest` | `1 / 1` | UI flow across `SearchScreen` and `SourceManagerScreen` |
| `Phase8DownloadsBackupStatsUnitTest` | `7 / 7` | Offline download persistence, pause/resume/cancel, retry, offline playback, non-destructive backup merge, statistics |
| `Phase8UiNavigationAndScreensTest` | `1 / 1` | End-to-end UI navigation across `HomeScreen`, `StatisticsScreen`, `MangaDetailScreen`, and `DownloadsScreen` |
| `Phase9FinalQaAuditUnitTest` | `2 / 2` | 120-manga / 360-chapter scale + statistics + backup/restore round-trip, cold restart survival (`1.2.0` / `versionCode = 120`) |
| `Phase9ResponsiveViewportUiTest` | `2 / 2` | Compact phone (`360x640`) and wide landscape tablet (`840x600`) responsive rendering |
| `Phase10SecurityHardeningUnitTest` | `8 / 8` | Anti-SSRF URL/DNS-rebinding blocking, HTTPS redirect downgrade guard, zip-entry caps, AES-GCM credential encryption, LAN HTTP policy |
| `Phase10SourceManagerSecurityUiTest` | `1 / 1` | Add Source dialog cleartext HTTP default rejection and explicit opt-in verification |
| `Phase11SourcePersistenceTest` | `5 / 5` | Encrypted key rotation/clear/persistence across restarts, source disconnect vs full purge, secret-free backup |
| `Phase11SourceManagerPersistenceUiTest` | `1 / 1` | UI verification of Source Manager edit, key management, and disconnect modes |
| `Phase12BackgroundDownloadUnitTest` | `8 / 8` | Background `ChapterDownloadWorker` retries, crash recovery, pauseAll/resumeAll/cancelAll, FIFO concurrency gate, disconnected source guard |
| `Phase12NotificationPermissionGateUiTest` | `1 / 1` | Runtime notification permission gating on download triggers |
| `Phase13ReaderEnhancementUnitTest` | `7 / 7` | O(1) CBZ central-directory access, volume-key preference bounds, spread slot builder, cover offset persistence |
| `Phase13ReaderUiTest` | `4 / 4` | Reader settings bottom sheet, brightness dimmer overlay, chapter drawer sheet, hardware volume key paging |
| `Phase14PowerToolsUnitTest` | `6 / 6` | Multi-select Library batch actions, detail chapter filter/batch read, history selective & full clear |
| `Phase14PowerToolsUiTest` | `3 / 3` | Batch selection bar, chapter filter/mark UI, and history management UI |
| `Phase15WebConnectorsSyncUnitTest` | `8 / 8` | MangaDex, OPDS 1.2, Custom JSON, HTML Selector Jsoup extraction, same-origin WebView cookies without UA spoofing, backup/sync safety, `LibraryUpdateWorker` |
| `Phase15WebConnectorsSyncUiTest` | `3 / 3` | Source preset dialog, Settings sync schedule & watched folder UI, `InAppBrowserScreen` safety & controls |
| `PartASourceManagerFixesUnitTest` | `4 / 4` | Strict connector JSON parsing, duplicate `sourceId` guard, `saveApiKey` error containment, config sync, LAN HTTP `Authorization` & cookies |
| `PartASourceManagerFixesUiTest` | `2 / 2` | Connector chip switching state reset, async `SaveSourceState` dialog waiting, duplicate/JSON inline errors |
| `PartBWebtoonAndReaderUnitTest` | `4 / 4` | Bounded webtoon decode sizes & `allowHardware(false)`, aspect ratio bounds, CDN subdomain `Referer` & streaming disk cache, lazy-load & invalid CSS errors, HTTP 200 anti-bot & 429 `RateLimited` |
| `PartBWebtoonAndReaderUiTest` | `4 / 4` | 10x tall webtoon strip rendering without clipping/gaps, zoomed vertical scrolling & progress throttling, `Loading` without 24-page flash, `observeSession` deduplication |
| `PartCWorkerAndReleaseUnitTest` | `3 / 3` | Version `1.2.0` (`120`), `User-Agent: MangaFlow/1.2.0 (Android)`, archived source skipping, pacing delay, batch limit, auth/block & 429 surfacing |
| `PartCBrowserAndNavigationUiTest` | `1 / 1` | `InAppBrowserRoute` bottom bar hidden & third-party WebView cookies disabled |
| **TOTAL** | **141 / 141** | **100% Pass Rate across 37 Suites (`0` Failures, `0` Errors, `0` Lint Errors)** |
