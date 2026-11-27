# Changelog

All notable changes to **MangaFlow** are documented in this file.

## [0.2.0-phase2] — 2026-11-27

### Added
- **Domain UI Models & Load State:** Added `UiLoadState<T>` (`Loading`, `Success`, `Error`), `ReadingStatus`, `LibraryLayoutMode`, `LibrarySortOption`, `ReaderMode`, `ReadingDirection`, `ReaderBackground`, `ReaderPreferences`, `MangaItem`, `ChapterItem`, `ReadingHistoryItem`, and `CollectionStats`.
- **Reusable Material 3 Design System Components:**
  - `MangaCoverArt` (editorial gradient cover surface with spine highlight, monogram watermark, and format badge)
  - `MangaGridCard`, `MangaListRowCard`, and `ContinueReadingHeroCard`
  - `ReadingProgressBar` (animated accessible linear progress bar) and `ReadingStatusBadge`
  - `LoadingStateView` (animated skeleton pulse placeholders), `EmptyStateView`, and `ErrorStateView` (with retry callback)
  - `SectionHeader`, `StatusFilterChipRow`, and `CollectionStatsRow`
- **Polished Phase 2 Screens (Phone-Responsive, Dark & Light Themes):**
  - `HomeScreen`: Collection statistics row, Continue Reading hero card, Recently Read horizontal carousel, Recently Added list, and Loading/Empty/Error transitions.
  - `LibraryScreen`: Adaptive phone Grid (`GridCells.Adaptive(152.dp)`) and List layouts, status & favorites filter chips, sort dropdown menu, and empty/filter-reset states.
  - `SearchScreen`: Pill search input with live query & status filtering, clear query button, and unmatched-query reset state.
  - `HistoryScreen`: Chronological reading entries with relative timestamps, page progress bars, and one-tap chapter resumption.
  - `MangaDetailScreen`: Editorial header with cover art, interactive Favorite & `ReadingStatus` controls, category chips, synopsis card, and progress-aware chapter list.
  - `ReaderScreen`: Fullscreen manga reader UI with animated top/bottom HUD toggle, `Vertical`, `Horizontal`, `Single page`, and `Double page` modes, `RTL`/`LTR` direction toggle, `Obsidian`/`Pure Black`/`Warm Paper` canvas tones, and interactive page slider.
  - `SettingsScreen`: Grouped Material 3 cards for Appearance Theme, Reader Defaults, optional temporary Phase 2 UI Preview Showcase switch, and About/Privacy summary.
- **UI Preview & Automated Visual Verification:** Added `MangaFlowPreviewData` (strictly for `@Preview` and optional temporary UI inspection; cold launch defaults to honest Empty State) and 11 new Robolectric + Compose UI tests (`Phase2UiFoundationTest`) rendering 9 native Skia PNG screen captures.

## [0.1.0-phase1] — 2026-11-27

### Added
- Initialized Kotlin `2.0.21` + Gradle `8.8` + AGP `8.5.2` Android project (`com.mangaflow.app`, `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`).
- Established Clean Layered MVVM package layout (`core`, `domain`, `data`, `presentation`).
- Implemented constructor-based dependency injection (`AppContainer`, `DefaultAppContainer`, `AppViewModelProvider`, `MainViewModel`).
- Created custom Material 3 `MangaFlowTheme` supporting Dark-first (`DARK`), `LIGHT`, and `SYSTEM` appearance modes with edge-to-edge system bar synchronization.
- Implemented type-safe Jetpack Compose Navigation (`MangaFlowRoute`, `MangaFlowAppState`, `MangaFlowNavHost`, `MangaFlowApp`) with adaptive Material 3 bottom navigation bar and Phase 1 foundation destinations.
- Added custom vector adaptive launcher icon (`ic_launcher` / `ic_launcher_round`).
- Added JUnit 4 + Coroutines unit tests and Robolectric `4.14.1` + Compose UI navigation & theme tests.
