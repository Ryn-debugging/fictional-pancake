# Phase 5 — Reader Engine (& Phase 4 ZIP + Persistence Completion) Checklist

**Goal:** Complete Phase 4 `.zip` archive import and Room restart persistence verification, and build the full **Phase 5 Reader Engine** supporting vertical scroll, RTL/LTR horizontal pager, double-page spread, zoom/pan + double-tap zoom, fit width/fit screen scaling, fullscreen immersive mode, adjacent chapter switching, loading/error/retry UI states, bounded adjacent page preloading, and scroll-offset resume across restarts.

---

## 1. Phase 4 Completion — `.zip` Archives & Restart Persistence
- [x] Update `FileFormatValidator` (`isArchiveName`, `classifyByExtension`, `mimeTypeForFilename`) to accept `.zip` alongside `.cbz` archives with binary magic-byte inspection.
- [x] Update `ComicInfoMetadataParser.inferFromDisplayName` and `CbzArchiveInspector` to strip `.zip` extensions and report CBZ/ZIP archive diagnostics cleanly.
- [x] Update `SafLocalImportRepository` to import `.zip` archives in document and folder-tree flows with `"ZIP"` `formatLabel` (vs `"CBZ"`), and update `LibraryScreen` import dialog copy (`".cbz / .zip"`).
- [x] Extend `FileFormatAndMetadataUnitTest` and `LocalImportIntegrationTest` (`6/6` tests passing) to verify `.zip` archive import (`CbzPageFetcher` page streaming, `"ZIP"` format label) and full file-backed Room restart persistence (`close()` -> fresh `MangaFlowDatabase` + `DefaultAppContainer`).

## 2. Domain Models, Navigation & ViewModel Integration (`versionCode = 5`, `versionName = "0.5.0"`)
- [x] Add `ReaderScaleType` (`FIT_SCREEN`, `FIT_WIDTH`) and `scaleType` preference to `ReaderPreferences`.
- [x] Extend `ReaderSessionModel` with `initialScrollOffset`, `previousChapterId`, `nextChapterId`, and `chapterNumberLabel`.
- [x] Update `ReaderViewModel` to compute sorted `previousChapterId`/`nextChapterId`, restore saved `initialScrollOffset`, toggle `ReaderScaleType`, coalesce `recordPageProgress(mangaId, chapterId, currentPage, totalPages, scrollOffset)`, and auto-promote `ReadingStatus.PLAN_TO_READ` to `ReadingStatus.READING`.
- [x] Update `MangaFlowAppState.navigateToReader(replaceCurrent = ...)` and `MangaFlowNavHost` to wire `scrollOffset` persistence and in-reader `onNavigateToChapter` transitions cleanly onto the back stack.

## 3. Full Reader Engine UI (`ReaderScreen.kt` & Coil Image Pipeline)
- [x] **Vertical Scroll Mode (`ReaderMode.VERTICAL_SCROLL`):** `LazyColumn` initialized with `initialFirstVisibleItemIndex` & `initialFirstVisibleItemScrollOffset`, reporting live page index and scroll offset to Room.
- [x] **Horizontal Pager & Spread Modes (`ReaderMode.HORIZONTAL_PAGER`, `ReaderMode.DOUBLE_PAGE`):** `HorizontalPager` with RTL `reverseLayout` / LTR paging, bidirectional sync with slider and Next/Previous buttons, plus left/center/right tap zones.
- [x] **Zoom, Pan & Double-Tap Zoom:** Pinch-to-zoom (`1f..4f`), pan bounds while zoomed, double-tap toggle (`1f` <-> `2.25f`), zoom reset on page turn, and accessible `reader_reset_zoom_button` indicator.
- [x] **Fit Width / Fit Screen Scaling:** Top HUD `reader_scale_toggle_button` toggling `ReaderScaleType.FIT_SCREEN` and `ReaderScaleType.FIT_WIDTH`.
- [x] **Fullscreen Immersive Mode:** Top HUD `reader_fullscreen_button` toggling HUD chrome and system bars via `WindowCompat.getInsetsController`.
- [x] **Adjacent Chapter Navigation:** Bottom HUD `reader_prev_chapter_button` and `reader_next_chapter_button` enabled dynamically based on `previousChapterId` / `nextChapterId`.
- [x] **Page Loading, Error & Retry States:** `SubcomposeAsyncImage` with `DirectPageUriMapper`, loading indicator, `reader_page_error_$pageNumber`, and `reader_page_retry_$pageNumber` recovery button.
- [x] **Bounded Preloading:** Enqueue current + next page at bounded `(1080, 1600)` `Precision.INEXACT` resolution in Coil without decoding full archives into RAM.

## 4. Verification, Documentation & Local Commit
- [x] Add `Phase5ReaderEngineTest` (`Phase5ReaderEngineTest` + `Phase5ReaderErrorStateTest`, `4/4` tests passing) covering vertical & horizontal navigation, RTL/LTR direction toggle, scale mode toggle, double-tap zoom + reset, fullscreen toggle, scroll-offset resume after simulated restart, prev/next chapter switching, and missing-image error/retry rendering.
- [x] Run `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace` (`42/42` tests passed, APK built cleanly, `No issues found.` in `lint-results-debug.txt`).
- [x] Create `phase5_checklist.md` and update `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, and `DEVELOPMENT_LOG.md`.
- [x] Create local commit `feat: implement manga reader engine` without pushing remotely.
