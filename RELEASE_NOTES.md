# MangaFlow v1.3.0 — Release Notes

**Release Date:** 2026-12-02  
**Application ID:** `com.mangaflow.app`  
**Version:** `1.3.0` (`versionCode = 130`)  
**Android Compatibility:** Android 8.0 (`minSdk = 26`) through Android 15 (`targetSdk = 35`)  

---

## Highlights of MangaFlow v1.3.0

### 1. Native Local PDF Support (Replacing Standalone Image Picker)
- Full `.pdf` import, WebP cover thumbnail generation (page 0), reading, multi-chapter filename grouping, folder import, and incremental **Watched Folders** syncing powered by Android's native `PdfRenderer` (`PdfDocumentHelper` + Coil `PdfPageFetcher`).
- Follows `CbzRandomAccess` safety standards: `UrlSecurityPolicy` checks, `%PDF-` magic-byte header validation, seekable `ParcelFileDescriptor` with bounded LRU cache fallback (`cacheDir/pdf_cache/`), and mid-range RAM bounds (`<= 1440 px` wide, `<= 4096 px` tall, `<= 4.5 MP` per page).
- Document file picker now accepts **CBZ / ZIP / PDF** (including extensionless SAF URIs via MIME/header sniffing) and guides users to *"Select Local Folder"* for image folders. Existing `IMAGE_FOLDER` and legacy `SINGLE_IMAGE` chapters remain fully readable.
- **Downgrade Notice:** Room schema remains `v5` with no destructive migration; `ChapterSourceFormat.PDF` is stored as `"PDF"` and would fall back to `CBZ` if an APK were manually downgraded to `<= 1.2.0`.

### 2. Webtoon 1-Tap Preset, Single Page Fixes & Rock-Solid HUD Center Tap
- Added 1-tap **`Webtoon`** preset chip in the Reader top HUD, Reader Settings sheet, and Settings (`VERTICAL_SCROLL` + `webtoonGapless = true` + `FIT_WIDTH`) without introducing duplicate `ReaderMode` enums.
- Removed `Card` borders/rounding on seamless webtoon strips and frameless `Single Page` / `Double Page` views; added dual aspect-ratio synchronization (`onDecodedDimensions` + `LaunchedEffect(painter.state)`).
- Fixed **`Single Page`** layout and mode switching: normal pages stay vertically centered without `verticalScroll` interference, tall strips scroll cleanly without remounting `SubcomposeAsyncImage`, and switching between `Webtoon`/`Vertical`/`Double Page` and `Single Page` preserves the current page instead of resetting to Page 1.
- Fixed center-tap HUD toggle jumping images upward by keeping `LazyColumn`/`HorizontalPager` `contentPadding` constant regardless of HUD visibility and locking `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES` on Android 9+.

### 3. Kotatsu-Style Source Catalog Main Screen & Browse Cache Cleanup
- Opening any enabled source (via **Source Manager** card header / *Browse* button or the **"Browse Sources"** strip in **Search**) opens `SourceCatalogScreen` directly with a cover grid of **Popular / Latest** titles, in-source search, infinite scroll pagination, quick-add `+`, and 1-tap detail caching/opening.
- Added automatic startup garbage collection (`MangaDao.purgeStaleBrowseCache`) removing unreferenced `in_library = 0` browse cache entries older than 7 days while preserving library titles, reading progress, and downloads.

### 4. Base Source (`MangaDex`), Proactive Rate Limiter & Quick Setup 1-Tap
- Fresh installs automatically register **MangaDex (Official API v5)** once via `DefaultSourceBootstrapper` (setting its seed flag strictly after persistence succeeds so user deletion is permanently respected).
- Added per-source `SourceRateLimiter` (`250 ms` min interval / ~4 req/s on `MangaDexSourceConnector`) to prevent HTTP `429` bursts during rapid catalog browsing.
- Simplified **Source Manager** & **Add Source** dialog with **Quick Setup 1-Tap** cards, `FlowRow` connector chips, inline setup guides, auto-slug `Source ID`, collapsible *Advanced Settings (Optional)*, bottom navigation/IME inset padding, and default HTML Selector template `"{baseUrl}/search?q={query}"` (+ `browseUrlTemplate = "{baseUrl}"`, preserving legacy saved JSON configs).

### 5. Kotatsu-Style Navigation Transitions
- Replaced Compose Navigation's slow 700 ms default cross-fade with directional ~180–240 ms transitions, horizontal slide push/pop for secondary screens, brief ~180 ms `KotatsuTabTransitionHost` loading on bottom-tab switches, and `contentKey = { it::class }` across screen `AnimatedContent` blocks to eliminate flicker and scroll-position resets.

---

## Verified Build Artifacts (`v1.3.0`)

- **Release Local APK (R8-minified, debug-signed for immediate local sideload testing on Android 8.0+):**
  `app/build/outputs/apk/releaseLocal/app-releaseLocal.apk` (`2,573,187` bytes / `2.45 MiB`)  
  SHA-256: `fdac5b04ee460980f7ee1ebbbb2498ed09f41facc71ff4eef251095fa65e748f`
- **Release APK (R8-minified & resource-shrunk, unsigned — ready for private release keystore signing):**
  `app/build/outputs/apk/release/app-release-unsigned.apk` (`2,564,995` bytes / `2.45 MiB`)  
  SHA-256: `e146e28f99138b28f766d3fd7c8c38f84b5fb8e389b9e77bbd25750fb750be7a`
- **Debug APK (Development & testing):**
  `app/build/outputs/apk/debug/app-debug.apk` (`20,329,417` bytes / `19.4 MiB`)  
  SHA-256: `0999fae334c45b79c3c0face1340aeb4598de9250b0a5ea83bc8180cef859895`

> **Release Signing Notice:** Public releases **must** use `assembleRelease` signed with a private release keystore (`MANGAFLOW_KEYSTORE_*` or `keystore.properties`). `releaseLocal` is debug-signed exclusively for local developer testing.
