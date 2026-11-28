# MangaFlow

**MangaFlow** is a native, offline-first, multi-source-ready Android manga and comic reader built with **Kotlin**, **Jetpack Compose**, **Material 3**, and **Room**. Inspired by Kotatsu's unified library design while maintaining its own clean architecture and UI, it supports local `.cbz`/`.zip` archives and image folders alongside future authorized online catalogs.

---

## Current Milestone Status

- **Phase 0 — Environment Inspection:** Completed
- **Phase 1 — Project Foundation:** Completed
- **Phase 2 — UI Foundation:** Completed
- **Phase 3 — Database:** Completed (Multi-source Room `2.6.1` + KSP `2.0.21-1.0.28`, all 7 entities, DAOs, explicit migrations, repositories, ViewModel integration)
- **Phase 4 — Local Import:** Completed (SAF `OpenMultipleDocuments` & `OpenDocumentTree` import for `.cbz`/`.zip` archives, `.jpg`/`.jpeg`/`.png`/`.webp` images, and local folders, binary header validation, `ComicInfo.xml` metadata extraction, cached WebP cover thumbnails, Coil `CbzPageFetcher` streaming, Room restart persistence)
- **Phase 5 — Reader Engine:** Completed (Vertical scroll offset restore, RTL/LTR `HorizontalPager` + double-page spreads, pinch/double-tap zoom & pan, Fit Screen / Fit Width scaling, immersive fullscreen, adjacent chapter switching, loading/error/retry page states, bounded adjacent-page preloading, `42/42` passing tests, `0` lint issues)
- **Phase 6 — Source Engine & Connectors:** Completed (Modular `MangaSourceConnector` + `MangaSourceEngine`, pure domain catalog & `SourceError` models, built-in `LocalMangaSourceConnector`, `AuthorizedJsonSourceConnector` over injectable `SourceHttpTransport`, multi-source Room caching, `ReaderViewModel` remote page resolution, `48/48` passing tests, `0` lint issues)
- **Phase 7 — Search, Filter & Source Manager:** Completed (Unified local + authorized remote catalog search, atomic JSON-backed `SearchHistoryRepository`, title/author/category suggestions, source/category/status/favorites filters, deterministic `LibrarySortOption` sorting, custom category CRUD & assignment, detail `"Add to Library"` / `"In Library"` toggling, and `SourceManagerScreen` with health probes & custom authorized JSON source registration, `54/54` passing tests, `0` lint issues)
- **Phase 8 — Download, Backup & Statistics:** Completed (Offline chapter download manager with pause/resume/cancel/retry/delete, duplicate prevention, offline-first reader playback, storage management, atomic JSON persistent preferences, schema-validated non-destructive backup/restore, `DownloadsScreen`, `StatisticsScreen`, and `HomeScreen` 7-day reading activity & offline dashboard, `62/62` passing tests, `0` lint issues)

---

## Tech Stack & Requirements

- **Language:** Kotlin `2.0.21` + KSP `2.0.21-1.0.28` (JVM target `17`, compiled on JDK `21`)
- **Build System:** Gradle `8.8` + Android Gradle Plugin `8.5.2`
- **Android SDK:** `minSdk = 26` (Android 8.0), `compileSdk = 35`, `targetSdk = 35` (Android 15)
- **UI & Navigation:** Jetpack Compose BOM `2024.10.01`, Material 3, Navigation Compose `2.8.4` (Kotlinx Serialization type-safe routes)
- **Persistence & Local Storage:** Room `2.6.1` (`room-runtime`, `room-ktx`, `room-compiler`, exported schemas in `app/schemas/`, explicit `DatabaseMigrations`), Android Storage Access Framework (`androidx.documentfile:documentfile:1.0.1`), atomic JSON persistence (`FileSearchHistoryRepository`, `PersistentUserPreferencesRepository`), non-destructive JSON `BackupRestoreRepository`
- **Image & Offline Pipeline:** Coil Compose `2.7.0` (`io.coil-kt:coil-compose`), custom `CbzPageFetcher` & `DirectPageUriMapper`, `DefaultOfflineDownloadManager`, and offline-first `LocalChapterPageLoader`
- **Source Engine & Networking:** Modular `DefaultMangaSourceEngine`, `LocalMangaSourceConnector`, `AuthorizedJsonSourceConnector`, `UrlConnectionSourceHttpTransport` (JSON + binary bytes), and Kotlinx Serialization JSON DTO mappers (`Json { ignoreUnknownKeys = true }`)
- **Dependency Injection:** Constructor-based DI via `AppContainer` and AndroidX `viewModelFactory`
- **Testing:** JUnit 4, Kotlinx Coroutines Test, Room Testing, Robolectric `4.14.1`, Jetpack Compose UI Test (`ui-test-junit4`)

---

## Setup & Build Commands

Ensure `ANDROID_HOME` (or `local.properties` `sdk.dir`) points to an Android SDK installation containing `platforms;android-35` and `build-tools;35.0.0`, and `JAVA_HOME` points to JDK 17 or JDK 21.

```bash
# Build debug APK
./gradlew assembleDebug

# Run JVM unit, Room SQLite/migration, and Robolectric Compose UI tests
./gradlew testDebugUnitTest

# Run Android Lint static analysis
./gradlew lintDebug
```

Debug APK output path:
```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## Known Environment Limitations

- In headless Linux environments without `/dev/kvm` hardware virtualization or connected `adb` devices, full Activity lifecycle, Compose UI rendering, Room SQLite persistence, and schema migrations are verified via **Robolectric 4.14.1 + Compose UI Test** under `./gradlew testDebugUnitTest`.

---

## Content Source Policy

MangaFlow prioritizes locally imported, legally obtained user content via the Android Storage Access Framework (SAF) through its built-in `LocalMangaSourceConnector`. Any third-party online catalog connected through `AuthorizedJsonSourceConnector` **must** expose an official, explicitly permitted JSON catalog endpoint (`SourceKind.AUTHORIZED_REMOTE`). MangaFlow performs no unauthorized web/HTML scraping, no DRM circumvention, and no authentication or access-control bypass.
