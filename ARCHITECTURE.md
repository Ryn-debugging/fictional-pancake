# MangaFlow — Architecture Documentation

## 1. Layered Architecture Overview

MangaFlow enforces a clean, unidirectional **MVVM + Repository** architecture divided into four package layers under `com.mangaflow.app`:

1. **`presentation/`** — Jetpack Compose screens, navigation graph (`MangaFlowNavHost`), UI state holders (`MangaFlowAppState`), and lifecycle-aware `ViewModel`s exposing immutable `StateFlow` state.
2. **`domain/`** — Pure Kotlin domain models (`ThemeMode`, future `Manga`, `Chapter`, `ReadingProgress`, `Category`), repository interfaces (`ThemePreferencesRepository`), and business use cases. Free of Android framework UI or database dependencies.
3. **`data/`** — Concrete offline-first repository implementations (Phase 1 `InMemoryThemePreferencesRepository`; expanding in Phases 3–7 with Room SQLite DAOs, Jetpack DataStore, SAF CBZ/folder importers, Coil page streaming, and JSON backup/restore).
4. **`core/`** — Cross-cutting infrastructure:
   - `core/common/`: `DispatcherProvider`, `AppResult` error wrapper.
   - `core/di/`: Constructor-based `AppContainer`, `DefaultAppContainer`, and `AppViewModelProvider`.
   - `core/designsystem/`: Material 3 `MangaFlowTheme` (`Color.kt`, `Type.kt`, `Shape.kt`, `Theme.kt`) and shared UI components (`FoundationDestinationScaffold`).

---

## 2. Dependency Injection Rules

- Dependencies are wired explicitly through constructor parameters via `AppContainer` (instantiated in `MangaFlowApplication`).
- `ViewModel` instances are constructed via AndroidX `viewModelFactory` initializers inside `AppViewModelProvider.Factory`.
- Tests inject fake or in-memory repositories directly into constructors or override `MangaFlowApplication.container` without code-generation overhead.

---

## 3. Navigation Graph

All routes are `@Serializable` types defined in `MangaFlowRoute.kt`:

- **Primary Bottom-Bar Destinations (`TopLevelDestination`):**
  - `HomeRoute`
  - `LibraryRoute`
  - `SearchRoute`
  - `SettingsRoute`
- **Full-Screen Secondary Destinations (Bottom Bar Hidden):**
  - `HistoryRoute`
  - `MangaDetailRoute(mangaId: Long)`
  - `ReaderRoute(mangaId: Long, chapterId: Long)`
