# MangaFlow v1.0.0 — Release Notes

**Release Date:** 2026-11-28  
**Application ID:** `com.mangaflow.app`  
**Version:** `1.0.0` (`versionCode = 100`)  
**Android Compatibility:** Android 8.0 (`minSdk = 26`) through Android 15 (`targetSdk = 35`)  

---

## Highlights of MangaFlow v1.0.0

### 1. Local-First Manga & Comic Import (SAF)
- Import `.cbz` and `.zip` archives, standalone or batch `.jpg`/`.jpeg`/`.png`/`.webp` images, single-chapter image folders, and multi-chapter series directories using the Android Storage Access Framework (`OpenMultipleDocuments` & `OpenDocumentTree`).
- Automatic `ComicInfo.xml` metadata extraction (`Series`, `Title`, `Number`, `Writer`, `Summary`, `Genre` -> categories) with filename heuristics fallback.
- Binary magic-byte header verification, zip-slip protection, OS junk filtering (`__MACOSX`, `.DS_Store`, `Thumbs.db`), and memory-safe WebP cover thumbnail generation.

### 2. Full-Featured Manga Reader Engine
- **Reading Modes:** Smooth Vertical Scroll (with exact `scrollOffset` restoration), Horizontal Pager (`RTL` Manga & `LTR` Comic directions), Single Page, and Double-Page Spreads.
- **Viewport Controls:** Pinch-to-zoom (`1x–4x`), pan clamping, double-tap quick zoom (`1x <-> 2.25x`), `Fit screen` / `Fit width` scaling, custom canvas tones (`Obsidian`, `Pure Black`, `Warm Paper`), and immersive fullscreen mode.
- **Seamless Continuity:** Automatic page & scroll-offset progress saving, `Prev Ch` / `Next Ch` switching, bounded adjacent-page preloading, and retryable per-page error states without unpacking entire archives into memory.

### 3. Unified Multi-Source Library, Search & Source Manager
- Unified Room v2 database supporting built-in `Local Storage` (`LOCAL`) alongside pluggable **Authorized JSON Catalog Connectors** (`AuthorizedJsonSourceConnector`) with strict source-scoped `(sourceId, sourceMangaKey)` isolation.
- Instant local search + concurrent search across enabled authorized sources, persistent recent search history, smart title/author/category suggestions, custom category creation & assignment, deterministic sorting, and a dedicated **Source Manager** screen with live connection health checks.
- **Strict Content Policy:** Zero unauthorized web scraping, zero DRM circumvention, and zero access-control bypass.

### 4. Offline Chapter Downloads, Non-Destructive Backup & Reading Statistics
- **Offline Downloads:** Page-by-page chapter download manager with duplicate prevention, pause/resume (skipping already saved pages), cancel cleanup, retry, storage footprint breakdown, and automatic offline-first playback in the Reader.
- **Safe JSON Backup & Restore:** Schema-validated (`schemaVersion = 1`) backup export and restore with preview confirmation dialog and transactional `NON_DESTRUCTIVE_MERGE` so existing user data is never silently overwritten.
- **Reading Insights:** Real-time library totals, completion rate, status & source distributions, 7-day reading activity chart, and chronological reading history.

---

## Verified Build Artifacts

- **Debug APK (Signed, immediately installable on devices/emulators):**
  `app/build/outputs/apk/debug/app-debug.apk` (`19,091,766` bytes / `19 MB`)
- **Release APK (R8-minified & resource-shrunk):**
  `app/build/outputs/apk/release/app-release-unsigned.apk` (`2,036,445` bytes / `2.0 MB`)

### Building & Signing a Production Release APK
To produce a signed `app/build/outputs/apk/release/app-release.apk`, supply your Android keystore credentials via environment variables (or `gradle.properties`) and run `./gradlew assembleRelease`:

```bash
export MANGAFLOW_KEYSTORE_PATH="/path/to/release-keystore.jks"
export MANGAFLOW_KEYSTORE_PASSWORD="your_store_password"
export MANGAFLOW_KEY_ALIAS="mangaflow"
export MANGAFLOW_KEY_PASSWORD="your_key_password"

./gradlew assembleRelease
```

### Installing via ADB
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
