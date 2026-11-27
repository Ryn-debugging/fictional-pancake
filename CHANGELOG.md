# Changelog

All notable changes to **MangaFlow** are documented in this file.

## [0.1.0-phase1] — 2026-11-27

### Added
- Initialized Kotlin `2.0.21` + Gradle `8.8` + AGP `8.5.2` Android project (`com.mangaflow.app`, `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`).
- Established Clean Layered MVVM package layout (`core`, `domain`, `data`, `presentation`).
- Implemented constructor-based dependency injection (`AppContainer`, `DefaultAppContainer`, `AppViewModelProvider`, `MainViewModel`).
- Created custom Material 3 `MangaFlowTheme` supporting Dark-first (`DARK`), `LIGHT`, and `SYSTEM` appearance modes with edge-to-edge system bar synchronization.
- Implemented type-safe Jetpack Compose Navigation (`MangaFlowRoute`, `MangaFlowAppState`, `MangaFlowNavHost`, `MangaFlowApp`) with adaptive Material 3 bottom navigation bar and Phase 1 foundation destinations (`Home`, `Library`, `Search`, `Settings`, `History`, `MangaDetail`, `Reader`).
- Added custom vector adaptive launcher icon (`ic_launcher` / `ic_launcher_round`).
- Added JUnit 4 + Coroutines unit tests and Robolectric `4.14.1` + Compose UI navigation & theme tests.
