# MangaFlow

**MangaFlow** (`v1.0.0`) is a native, offline-first, multi-source-ready Android manga and comic reader built with **Kotlin**, **Jetpack Compose**, **Material 3**, and **Room**. Inspired by Kotatsu's unified library workflow while maintaining its own clean architecture and UI, it supports local `.cbz`/`.zip` archives and image folders via the Android Storage Access Framework (SAF) alongside pluggable authorized JSON online catalogs, offline chapter downloads, non-destructive backups, and reading statistics.

---

## Milestone Status (v1.0.0 — Complete)

- **Phase 0 — Environment Inspection:** Completed
- **Phase 1 — Project Foundation:** Completed (`009e423`)
- **Phase 2 — UI Foundation:** Completed (`dd7f05e`)
- **Phase 3 — Database:** Completed (`8928888` — Multi-source Room `2.6.1` + KSP `2.0.21-1.0.28`, all 7 entities, DAOs, explicit `MIGRATION_1_2`, repositories, ViewModel integration)
- **Phase 4 — Local Import:** Completed (`58fb456` — SAF `OpenMultipleDocuments` & `OpenDocumentTree` for `.cbz`/`.zip` archives, `.jpg`/`.jpeg`/`.png`/`.webp` images, and local folders, binary header validation, `ComicInfo.xml` parsing, WebP thumbnails, Coil `CbzPageFetcher` streaming)
- **Phase 5 — Reader Engine:** Completed (`9480a5d` — Vertical scroll offset restore, RTL/LTR `HorizontalPager` + double-page spreads, pinch/double-tap zoom & pan, Fit Screen / Fit Width scaling, immersive fullscreen, chapter switching, loading/error/retry page states, bounded preloading)
- **Phase 6 — Source Engine & Connectors:** Completed (`95eefeb` — Modular `MangaSourceConnector` + `DefaultMangaSourceEngine`, pure domain catalog & `SourceError` models, built-in `LocalMangaSourceConnector`, `AuthorizedJsonSourceConnector` over `SourceHttpTransport`, multi-source Room caching)
- **Phase 7 — Search, Filter & Source Manager:** Completed (`53e16f1` — Unified local + authorized catalog search, persistent `FileSearchHistoryRepository`, suggestions, source/category/status/favorites filters, deterministic sorting, custom category CRUD & assignment, and `SourceManagerScreen`)
- **Phase 8 — Download, Backup & Statistics:** Completed (`1119b70` — Offline chapter download manager with pause/resume/cancel/retry/delete & duplicate prevention, offline-first reader integration, atomic persistent preferences, schema-validated `NON_DESTRUCTIVE_MERGE` backup/restore, `DownloadsScreen`, and `StatisticsScreen`)
- **Phase 9 — Final Testing & Release APK:** Completed (`v1.0.0`, `versionCode = 100`, **66/66** passing tests, `0` lint issues, verified Debug & R8-minified Release APKs — see [FINAL_TEST_REPORT.md](FINAL_TEST_REPORT.md) and [RELEASE_NOTES.md](RELEASE_NOTES.md))

---

## Tech Stack & Requirements

- **Language:** Kotlin `2.0.21` + KSP `2.0.21-1.0.28` (JVM target `17`, compiled on JDK `21`)
- **Build System:** Gradle `8.8` + Android Gradle Plugin `8.5.2` (R8 minification & resource shrinking enabled on `release`)
- **Android SDK:** `minSdk = 26` (Android 8.0), `compileSdk = 35`, `targetSdk = 35` (Android 15)
- **UI & Navigation:** Jetpack Compose BOM `2024.10.01`, Material 3, Navigation Compose `2.8.4` (Kotlinx Serialization type-safe routes)
- **Persistence & Local Storage:** Room `2.6.1` (exported schemas in `app/schemas/`, explicit `DatabaseMigrations`), Android Storage Access Framework (`androidx.documentfile:documentfile:1.0.1`), atomic JSON repositories (`FileSearchHistoryRepository`, `PersistentUserPreferencesRepository`), non-destructive JSON `DefaultBackupRestoreRepository`
- **Image & Offline Pipeline:** Coil Compose `2.7.0` (`io.coil-kt:coil-compose`), custom `CbzPageFetcher` & `DirectPageUriMapper`, `DefaultOfflineDownloadManager`, and offline-first `LocalChapterPageLoader`
- **Source Engine & Networking:** Modular `DefaultMangaSourceEngine`, `LocalMangaSourceConnector`, `AuthorizedJsonSourceConnector`, `UrlConnectionSourceHttpTransport` (JSON + binary bytes), and Kotlinx Serialization JSON DTO mappers
- **Dependency Injection:** Constructor-based DI via `AppContainer` and AndroidX `viewModelFactory`
- **Testing:** JUnit 4, Kotlinx Coroutines Test, Room Testing, Robolectric `4.14.1` (native Skia graphics), Jetpack Compose UI Test (`ui-test-junit4`)

---

## Setup, Build & Installation Commands

Ensure `ANDROID_HOME` (or `local.properties` `sdk.dir`) points to an Android SDK installation containing `platforms;android-35` and `build-tools;35.0.0`, and `JAVA_HOME` points to JDK 17 or JDK 21.

```bash
# Clean build outputs
./gradlew clean

# Build signed Debug APK (installable immediately)
./gradlew assembleDebug

# Build R8-minified Release APK (automatically signed if MANGAFLOW_KEYSTORE_* env/gradle props are set)
./gradlew assembleRelease

# Run all 66 JVM unit, Room SQLite/migration, scale, and Robolectric Compose UI tests
./gradlew testDebugUnitTest

# Run Android Lint static analysis (0 errors, 0 warnings)
./gradlew lintDebug
```

### Verified APK Output Paths
- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk` (`19,091,766` bytes / `19 MB`)
- **Release APK:** `app/build/outputs/apk/release/app-release-unsigned.apk` (`2,036,445` bytes / `2.0 MB`, or `app-release.apk` when `MANGAFLOW_KEYSTORE_PATH`, `MANGAFLOW_KEYSTORE_PASSWORD`, `MANGAFLOW_KEY_ALIAS`, and `MANGAFLOW_KEY_PASSWORD` are configured)

```bash
# Install Debug APK onto a connected Android device or emulator
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Known Environment Limitations

- **Headless CI/VM Verification:** In Linux build environments without `/dev/kvm` hardware virtualization or connected `adb` hardware, full Activity lifecycle, multi-screen Compose UI rendering (`360x640`, `412x915`, `840x600`), SAF/archive streaming, Room SQLite persistence, and schema migrations are verified via **Robolectric 4.14.1 (Native Skia) + Compose UI Test** (`66/66` tests passing).
- **Release Signing Credentials:** No production keystore is committed to version control for security; `app/build.gradle.kts` reads `MANGAFLOW_KEYSTORE_*` environment variables or Gradle properties when building a signed production `app-release.apk`.
- **Authorized External Sources:** Built-in `LocalMangaSourceConnector` works out of the box offline. Third-party online sources require user registration of an official, explicitly permitted JSON catalog endpoint in **Source Manager**.

---

## Content Source Policy

MangaFlow prioritizes locally imported, legally obtained user content via the Android Storage Access Framework (SAF) through its built-in `LocalMangaSourceConnector`. Any third-party online catalog connected through `AuthorizedJsonSourceConnector` **must** expose an official, explicitly permitted JSON catalog endpoint (`SourceKind.AUTHORIZED_REMOTE`). MangaFlow performs no unauthorized web/HTML scraping, no DRM circumvention, and no authentication or access-control bypass.
