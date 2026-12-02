# MangaFlow Architecture Overview (`v1.2.0`)

**MangaFlow** (`com.mangaflow.app`) is an offline-first Android manga/webtoon reader and multi-source manager built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room SQLite**, **WorkManager**, and **Coil**.

---

## 1. Layered Architecture

- **Presentation Layer (`app/src/main/java/com/mangaflow/app/presentation/`)**
  - Material 3 Jetpack Compose screens wired via type-safe Navigation routes (`MangaFlowNavHost`, `MangaFlowAppState`).
  - Dedicated ViewModels exposing immutable `StateFlow` UI state (`ReaderViewModel`, `SourceManagerViewModel`, `MainViewModel`, and library/downloads/settings ViewModels).
  - Adaptive navigation chrome hides the bottom navigation bar on immersive/full-screen routes, including `ReaderRoute` and `InAppBrowserRoute`.
- **Domain Layer (`app/src/main/java/com/mangaflow/app/domain/`)**
  - Source models, connector configuration models (`ConnectorConfigModels`), `SourceError` hierarchy (`Unauthorized`, `AccessBlocked`, `RateLimited`, `Timeout`, `NetworkError`, etc.), repository contracts (`MangaSourceRepository`), and reader session abstractions (`UiLoadState`).
- **Data & Core Layers (`app/src/main/java/com/mangaflow/app/data/`, `app/src/main/java/com/mangaflow/app/core/`)**
  - Offline-first Room persistence, local archive/folder importers, remote source connectors, Coil image loading pipeline, AES-GCM credential encryption, and WorkManager background workers.

---

## 2. Multi-Source Room Database Schema (`MangaFlowDatabase` v5)

- **Schema Version:** `5` (8 Room tables), with exported JSON schemas `2.json`–`5.json` under `app/schemas/.../MangaFlowDatabase/`.
- **Explicit Migrations (`DatabaseMigrations`):** `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`, and `MIGRATION_4_5`.
- **Key Entities & Evolution:**
  - `manga_sources`: Extended across v3–v5 with `connector_type`, `allow_local_cleartext_http`, `timeout_millis`, `max_page_size`, `is_archived`, `connector_config_json`, and `use_webview_cookies`.
  - `downloads`: Extended with `attempt_count` for background retry tracking (`ChapterDownloadWorker`).
  - `watched_folders`: Tracks user-configured local library folders for local import/monitoring alongside manga, chapters, reading progress/history, and source catalog metadata.

---

## 3. Local Importer & Archive Handling

- **CBZ & Directory Support:** `CbzRandomAccess` provides O(1) indexed page entry lookup inside `.cbz` archives instead of linear ZIP scans.
- **Watched Folders:** Scanned directories register local series and chapters cleanly in the local Room catalog with offline reading support.

---

## 4. Reader & Webtoon Engine

- **Reader Pipeline (`ReaderScreen`, `ReaderViewModel`):**
  - Supports **Paged (LTR/RTL)** and **Webtoon** vertical strip modes with screen brightness dimmer, hardware volume-key navigation, and cover spread offset support.
  - **Gapless Webtoon Layout:** Page aspect ratio bounds are expanded to `0.02f..10f` and cached via session `pageAspectRatios` to prevent tall webtoon strips from cropping or leaving side gaps, and to reduce post-decode layout jumps.
  - **Safe Bitmap Decoding:** Decode requests enforce safe GPU texture bounds (`<= 4096 px`, `ORIGINAL` capped at `2048x4096`) with `allowHardware(false)` on tall strip rendering paths.
  - **Scroll & Zoom Ergonomics:** Vertical scroll continues smoothly across zoomed panels via `dispatchRawDelta` overflow propagation; scroll offset/progress writes are throttled and deduplicated with `distinctUntilChanged()` (plus guarded teardown against concurrent DB close).
  - **Clean Loading Transitions:** Remote chapter navigation surfaces `UiLoadState.Loading` cleanly without flashing placeholder pages while fetching.
- **Image Pipeline (`MangaFlowApplication`, `RemoteSourceImageFetcher`):**
  - `RemoteSourceImageFetcher` streams remote images incrementally via `downloadToStream` rather than buffering full images simultaneously in memory as byte arrays.
  - Resolves cross-subdomain CDN requests safely via `isSameSiteOrRelatedHost` so `Referer` headers propagate to media CDN subdomains without leaking credentials to unrelated third-party hosts.

---

## 5. Multi-Source Connector Engine, Security & In-App Browser

- **Connectors (`DefaultMangaSourceEngine`, `SourceManagerScreen`, `SourceManagerViewModel`):**
  - Built-in connectors & presets: `MangaDexSourceConnector`, `OpdsCatalogSourceConnector`, `CustomJsonMappingConnector`, and `HtmlSelectorSourceConnector`.
  - **Strict Validation & Form Isolation:** Switching connector type chips cleanly resets stale presets, `sourceId`, `baseUrl`, and `useWebViewCookies`. Malformed JSON configs or invalid CSS selectors (`QueryParser`/`Selector`) surface explicit errors instead of falling back silently. Duplicate `sourceId` creation is rejected rather than overwriting existing sources, and `SaveSourceState` handles async persistence cleanly.
  - **Webtoon HTML Extraction:** `HtmlSelectorSourceConnector` supports expanded lazy-load attributes (`data-src|data-lazy-src|data-original|data-url|src`) by default.
- **Network Transport & Security (`SourceHttpTransport`, `UrlSecurityPolicy`, `network_security_config.xml`):**
  - **Anti-Bot & Rate Limits:** Distinguishes real anti-bot gates from harmless scripts on HTTP `200` (`detectAntiBotChallengeReason`) and maps HTTP `429` with `Retry-After` parsing (`parseRetryAfterSeconds`) to `SourceError.RateLimited`.
  - **Honest Client Identity:** Sends `User-Agent: MangaFlow/1.2.0 (Android)` (`BuildConfig.VERSION_NAME`) without browser spoofing.
  - **Opt-In Local LAN HTTP Support:** `network_security_config.xml` permits cleartext HTTP while `UrlSecurityPolicy` strictly enforces HTTPS by default and permits cleartext HTTP, same-origin `Authorization` headers, and cookies only for explicitly opted-in private/LAN hosts (e.g., Komga/Kavita/LANraragi on `192.168.x.x`).
  - **Encrypted Credentials:** Sensitive API keys and tokens are stored using AES-GCM (`SourceCredentialStore`) with `runCatching`-guarded persistence.
- **In-App Browser (`InAppBrowserScreen`):**
  - Renders with third-party cookies disabled (`setAcceptThirdPartyCookies(this, false)`) and hides the bottom navigation bar (`MangaFlowAppState.shouldShowBottomBar`) for unobstructed authentication/troubleshooting flows.

---

## 6. Downloads & Background Sync (`WorkManager`)

- **Chapter Downloads (`ChapterDownloadWorker`):** Handles queued chapter downloads with retry accounting (`attempt_count`), notification permission gating, and local file management.
- **Library Updates (`LibraryUpdateWorker`, `UpdateNotifications`):**
  - Skips archived (`isArchived`), disabled, and unregistered sources before counting toward the per-run batch limit.
  - Enforces polite scraping hygiene: `500 ms` pacing delay (`requestDelayMillis`) between remote manga requests and a `30`-item cap per sync run (`maxRemoteMangaPerRun`).
  - Implements a per-source circuit breaker on `Unauthorized`, `AccessBlocked`, and `RateLimited` failures, updates source availability immediately via `DefaultMangaSourceEngine.recordFailureAvailability`, surfaces actionable status notifications (`ACTION_REQUIRED_NOTIFICATION_ID = 5002` / `notifySourceActionRequired`), and exports structured WorkManager output keys (`KEY_ATTEMPTED_REMOTE`, `KEY_NEW_CHAPTERS`, `KEY_AUTH_BLOCKED_SOURCES`, `KEY_RATE_LIMITED_SOURCES`, `KEY_LAST_SYNC_ERROR`).

---

## 7. Release Pipeline & Legal Compliance

- **Versioning (`app/build.gradle.kts`):** `versionName = "1.2.0"`, `versionCode = 120` (`minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`).
- **Build Variants:**
  - `release`: Production R8 minified & resource-shrunk APK (`~2.4 MiB`), signed with a private release keystore before public distribution.
  - `releaseLocal`: Minified local sideload testing build signed with the debug keystore — **strictly for local testing, never for public release**.
  - `debug`: Unminified local development APK (`~19.3 MiB`).
- **Runtime Profile Delivery:** Bundles `androidx.profileinstaller` without claiming a custom app-specific Baseline Profile file.
- **Legal Documentation:** Repository root includes Apache-2.0 [`LICENSE`](LICENSE), [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md), and [`DISCLAIMER.md`](DISCLAIMER.md), mirrored in-app via `settings_about_body`.
