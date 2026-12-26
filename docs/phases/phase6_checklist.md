# Phase 6 — Source Engine & Connectors Checklist

**Goal:** Build the modular, policy-compliant **Phase 6 Source Engine & Connectors** layer isolating domain source contracts from wire DTOs and Room entities, implementing the built-in `LOCAL` connector (`LocalMangaSourceConnector`), a standard **Authorized JSON Catalog Connector** (`AuthorizedJsonSourceConnector`) over an injectable HTTP transport (`SourceHttpTransport` + `UrlConnectionSourceHttpTransport`), thread-safe registry & multi-source Room caching (`DefaultMangaSourceEngine`), and seamless `ReaderViewModel` integration.

---

## 1. Domain Source Layer (`app/src/main/java/com/mangaflow/app/domain/source/`)
- [x] `SourceDomainModels.kt`: Pure domain models (`SourceMetadata`, `SourceMangaIdentity` with non-blank validation, `SourceConfiguration`, `SourceHealthState`, `SourceAvailabilityStatus`, `SourceError` sealed hierarchy + `SourceErrorException`, `SourceSearchQuery`, `CatalogMangaSummary`, `CatalogMangaDetails`, `CatalogChapter`, `CatalogPage`, `CatalogSearchPage`, `SourceCatalogEntry`, `CachedSourceManga`, `SourceSearchOutcome`) completely decoupled from Room entities and JSON DTOs.
- [x] `MangaSourceContracts.kt`: `MangaSourceConnector` and `MangaSourceEngine` domain interfaces.
- [x] `MangaUiModels.kt` & `DatabaseMappers.kt`: Preserved full Phase 1–5 compatibility while propagating `sourceId`, `sourceMangaKey`, and `sourceChapterKey` into `MangaItem` and `ChapterItem`.

## 2. Data Source Layer (`app/src/main/java/com/mangaflow/app/data/source/`)
- [x] **DTOs & Strict Mappers (`dto/JsonCatalogDtos.kt`, `mapper/SourceDtoMappers.kt`):** `@Serializable` JSON DTOs (`JsonCatalogResponseDto`, `JsonMangaDto`, `JsonChapterListResponseDto`, `JsonChapterDto`, `JsonPageListDto`, `JsonPageItemDto`, `JsonHealthDto`) mapped with `Json { ignoreUnknownKeys = true }` and rejecting missing mandatory fields or malformed payloads with `SourceError.InvalidPayload`.
- [x] **Injectable HTTP Transport (`network/SourceHttpTransport.kt`):** `SourceHttpTransport` interface + `UrlConnectionSourceHttpTransport` (`HttpURLConnection`, explicit `connectTimeout`/`readTimeout`, `withTimeout`) mapping timeouts, network failures (`UnknownHostException`/`ConnectException`/`IOException`), HTTP `401/403`, `404`, and `4xx/5xx` statuses into typed `SourceError`s.
- [x] **Connectors (`connector/`):**
  - `LocalMangaSourceConnector`: Built-in `LOCAL` connector querying local manga/chapters/pages through `MangaRepository`, `ChapterRepository`, and `LocalChapterPageLoader`.
  - `AuthorizedJsonSourceConnector`: Standard connector strictly for explicitly permitted JSON catalog endpoints (zero unauthorized scraping, HTML parsing, DRM bypass, or auth circumvention).
- [x] **Engine & Multi-Source Room Persistence (`DefaultMangaSourceEngine.kt`):** Thread-safe connector registry, configuration management, Room `manga_sources` sync, disabled-source guard (`SourceError.SourceDisabled`), and non-destructive multi-source caching under `(sourceId, sourceMangaKey)`.
- [x] **DI & Reader Integration (`AppContainer.kt`, `AppViewModelProvider.kt`, `LocalChapterPageLoader.kt`, `ReaderViewModel.kt`, `AndroidManifest.xml`):** Exposed `sourceEngine` & `sourceHttpTransport` on `AppContainer`, registered `LocalMangaSourceConnector` by default, added `android.permission.INTERNET`, and resolved `ChapterSourceFormat.REMOTE` pages as `ReaderPageSource.DirectUri` via `MangaSourceEngine`.

## 3. Comprehensive Tests (`Phase6SourceEngineTest.kt`)
- [x] **Registration & Identification:** Built-in `LOCAL` registration + dynamic registration/unregistration of multiple `AuthorizedJsonSourceConnector` instances synced with Room `manga_sources`.
- [x] **Full Connector Workflow:** `checkSourceAvailability`, `searchAllEnabledSources`, `fetchAndCacheMangaDetails` into Room (with genres & chapters), `getChapterPages`, and opening remote chapters inside `ReaderViewModel`.
- [x] **Errors, Timeouts & Disabled Guard:** Slow transport timeout (`SourceError.Timeout`), `SocketTimeoutException`, `UnknownHostException` / `IOException` (`SourceError.NetworkError`), HTTP `401` (`SourceError.Unauthorized`), HTTP `503` (`SourceError.HttpStatusError`), and disabled source queries (`SourceError.SourceDisabled`).
- [x] **Invalid Payloads:** Truncated JSON, HTML error pages, and JSON missing mandatory fields returning `SourceError.InvalidPayload` safely without crashing.
- [x] **Multi-Source Isolation:** `LOCAL`, `OPEN_COMICS_EN`, and `OPEN_COMICS_ID` sharing identical `sourceMangaKey = "manga-001"` coexist in Room with independent IDs, chapters, metadata, and health statuses without overwriting one another.

## 4. Build, Verification, Docs & Commit (`versionCode = 6`, `versionName = "0.6.0"`)
- [x] Run `./gradlew assembleDebug testDebugUnitTest lintDebug --stacktrace --console=plain` (`100%` passing tests, `0` lint issues).
- [x] Update `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, and `DEVELOPMENT_LOG.md` explicitly documenting the modular source engine and authorized-API-only policy.
- [x] Create local commit `feat: implement modular manga source engine` without pushing remotely.
