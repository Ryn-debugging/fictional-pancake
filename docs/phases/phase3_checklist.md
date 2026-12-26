# Phase 3 — Database Implementation Checklist

**Status:** Completed (`28/28` tests passing, `0` lint issues)

---

## 1. Gradle & Room Schema Configuration
- [x] Added `ksp = "2.0.21-1.0.28"` and `room = "2.6.1"` to `gradle/libs.versions.toml` and `app/build.gradle.kts`.
- [x] Configured Room schema export (`app/schemas/com.mangaflow.app.data.local.database.MangaFlowDatabase/2.json`).

## 2. Room Entities, TypeConverters & Database (`data/local/database/`)
- [x] Implemented `MangaFlowTypeConverters`.
- [x] Implemented all 7 entities (`MangaSourceEntity`, `MangaEntity`, `ChapterEntity`, `ReadingProgressEntity`, `CategoryEntity`, `MangaCategoryCrossRef`, `DownloadEntity`).
- [x] Implemented SQL projection tuples (`DatabaseProjections.kt`).
- [x] Implemented `MangaFlowDatabase` and explicit non-destructive `DatabaseMigrations.MIGRATION_1_2` (zero `fallbackToDestructiveMigration()`).

## 3. DAOs (`data/local/database/dao/`)
- [x] Implemented `MangaSourceDao`, `MangaDao`, `ChapterDao`, `ReadingProgressDao`, `CategoryDao`, and `DownloadDao`.

## 4. Domain Models, Repository Contracts & Implementations
- [x] Added domain persistence models and 6 repository interfaces (`MangaSourceRepository`, `MangaRepository`, `ChapterRepository`, `ReadingProgressRepository`, `CategoryRepository`, `DownloadRepository`).
- [x] Implemented `DatabaseMappers.kt` and all 6 `Room*Repository` classes.

## 5. DI & ViewModel Integration
- [x] Wired `MangaFlowDatabase` and all 6 repositories into `AppContainer` / `DefaultAppContainer`.
- [x] Implemented and wired `HomeViewModel`, `LibraryViewModel`, `SearchViewModel`, `HistoryViewModel`, `MangaDetailViewModel`, and `ReaderViewModel`.

## 6. Automated Database, Migration & Repository Tests
- [x] `MangaFlowDatabaseTest` (`6/6` passed)
- [x] `DatabasePersistenceAndMigrationTest` (`2/2` passed)
- [x] `Phase3ViewModelIntegrationTest` (`1/1` passed)
- [x] Phase 1 & Phase 2 Regression Tests (`19/19` passed)
- [x] `./gradlew assembleDebug testDebugUnitTest lintDebug` (`28/28` passed, `No issues found.`)

## 7. Documentation & Local Git Commit
- [x] Updated `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, and `DEVELOPMENT_LOG.md`.
- [x] Created local Git milestone commit (`8928888`).
