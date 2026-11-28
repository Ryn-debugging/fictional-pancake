# Phase 8 — Download, Backup & Statistics Checklist

**Goal:** Deliver real offline chapter downloads and storage management (`OfflineDownloadManager`, `DefaultOfflineDownloadManager`, `DownloadsScreen`, `DownloadsViewModel`, per-chapter download controls on `MangaDetailScreen`), offline-first reader integration (`LocalChapterPageLoader` & `ReaderViewModel`), persistent user preferences (`PersistentUserPreferencesRepository`), lossless non-destructive JSON backup & restore (`BackupRestoreRepository`, `DefaultBackupRestoreRepository`, `SettingsViewModel`, `SettingsScreen` confirmation dialog), and comprehensive reading/collection statistics (`StatisticsModels`, `StatisticsViewModel`, `StatisticsScreen`, and `HomeScreen` activity summary).

---

## 1. Offline Chapter Downloads, Offline Reader & Storage Management (`versionCode = 8`, `versionName = "0.8.0"`)
- [x] `SourceHttpTransport.kt` & `UrlConnectionSourceHttpTransport`: Extended transport contract with binary `getBytes(url, headers, timeoutMillis)` supporting `http://`, `https://`, and local `file://` URIs cleanly with explicit timeouts.
- [x] `OfflineDownloadManager.kt` & `DefaultOfflineDownloadManager.kt`: Stores downloaded chapter pages under `downloads/manga_${mangaId}/chapter_${chapterId}/page_0001.<ext>` (`png`/`jpg`/`webp`), enforces duplicate download prevention for `QUEUED`/`DOWNLOADING`/`COMPLETED`, updates Room `DownloadRepository` (`QUEUED -> DOWNLOADING -> COMPLETED` / `FAILED`), supports page-preserving `pauseDownload`/`resumeDownload`, `cancelDownload` directory cleanup, `retryDownload`, `deleteDownloadedChapter`, and computes `StorageUsageSummary` (`downloadedChaptersCount`, `downloadsBytes`, `thumbnailCacheBytes`) + `clearThumbnailCache()` / `deleteAllDownloads()`.
- [x] `LocalChapterPageLoader.kt` & `ReaderViewModel.kt`: Checks `DownloadRepository.getDownloadForChapter(chapterId)` first so completed offline chapters stream `ReaderPageSource.DirectUri` files in `NaturalOrderComparator` order even when the network or remote source is unavailable.
- [x] `MangaDetailViewModel.kt` & `MangaDetailScreen.kt`: Displays per-chapter offline status/progress and action controls (`detail_chapter_download_${chapter.id}`) for download, pause, resume, retry, and delete.
- [x] `DownloadsViewModel.kt`, `DownloadsScreen.kt`, `DownloadsRoute`: Displays live download queue, progress bars, Pause/Resume/Cancel/Retry/Delete buttons, and Storage Usage summary reachable from `SettingsScreen`, `HomeScreen`, and `LibraryScreen`.

## 2. Backup & Restore + Persistent User Preferences
- [x] `ThemePreferencesRepository.kt`, `InMemoryThemePreferencesRepository.kt`, `PersistentUserPreferencesRepository.kt`, `MainViewModel.kt`: Persists `ThemeMode` and `ReaderPreferences` atomically in JSON under `filesDir` while keeping `InMemoryThemePreferencesRepository` working for existing tests.
- [x] `BackupRestoreModels.kt` & `DefaultBackupRestoreRepository.kt`: Exports and validates `MangaFlowBackupPayload` (`schemaVersion = 1`, `appName = "MangaFlow"`), rejects malformed JSON or incompatible `schemaVersion` before touching Room, and performs transactional `NON_DESTRUCTIVE_MERGE` keyed by `(sourceId, sourceMangaKey)` and `(sourceId, sourceMangaKey, sourceChapterKey)` without overwriting or deleting existing user data.
- [x] `SettingsViewModel.kt` & `SettingsScreen.kt`: Added Storage Management card (`settings_clear_thumbnails_button`, `settings_open_downloads_button`), Backup & Restore card (`settings_export_backup_button` with `CreateDocument`, `settings_import_backup_button` with `OpenDocument` + preview confirmation dialog), and Statistics card (`settings_open_statistics_button`).

## 3. Reading & Collection Statistics
- [x] `StatisticsModels.kt` & `StatisticsViewModel.kt`: Computes `totalLibraryManga`, `totalChaptersInLibrary`, `totalChaptersCompleted`, `totalPagesRead`, `overallCompletionPercent`, `ReadingStatus` counts, `favoritesCount`, source distribution, 7-day reading activity (`recent7DaysChaptersRead`, `recent7DaysPagesRead`, daily buckets, recent history), and offline download metrics.
- [x] `HomeViewModel.kt`, `HomeScreen.kt`, `StatisticsScreen.kt`, `StatisticsRoute`: Preserves `CollectionStatsRow` and adds the Activity & Offline summary card (`home_open_statistics_button`) on `HomeScreen` alongside the full `StatisticsScreen` (`screen_statistics`).

## 4. Verification, Documentation & Local Commit
- [x] Created `Phase8DownloadsBackupStatsTest.kt` covering download lifecycle + persistence across restarts + pause/resume/cancel, failed download + retry, duplicate prevention, offline `ReaderViewModel` playback when network throws `IOException`, full `NON_DESTRUCTIVE_MERGE` backup export/import across DBs, malformed/incompatible `schemaVersion = 99` rejection, `StatisticsViewModel` calculations, and Robolectric Compose UI flows across `HomeScreen -> StatisticsScreen`, `LibraryScreen -> MangaDetailScreen` download, and `SettingsScreen -> DownloadsScreen`.
- [x] Executed `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace --console=plain`.
- [x] Updated `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `DEVELOPMENT_LOG.md`, and created `phase8_checklist.md`.
- [x] Created local Git commit `feat: implement downloads backup and statistics` without pushing remotely.
