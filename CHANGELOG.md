# Changelog

All notable changes to **MangaFlow** are documented in this file.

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
