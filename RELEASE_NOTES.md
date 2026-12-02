# MangaFlow v1.2.0 — Release Notes

**Release Date:** 2026-12-02  
**Application ID:** `com.mangaflow.app`  
**Version:** `1.2.0` (`versionCode = 120`)  
**Android Compatibility:** Android 8.0 (`minSdk = 26`) through Android 15 (`targetSdk = 35`)  

---

## Highlights of MangaFlow v1.2.0

### 1. Local-First Manga & Comic Import (SAF + Watched Folders)
- Import `.cbz` and `.zip` archives, standalone or batch `.jpg`/`.jpeg`/`.png`/`.webp` images, single-chapter folders, and multi-chapter series directories using Android SAF (`OpenMultipleDocuments` & `OpenDocumentTree`).
- Incremental **Watched Folders** scanning detects new archives automatically without duplicating existing chapters.
- Automatic `ComicInfo.xml` metadata extraction, binary magic-byte header validation, zip-slip protection, OS junk filtering, and memory-safe WebP cover thumbnail generation.

### 2. Webtoon-Ready Reader Engine & Memory Optimization
- **Reading Modes:** Smooth Vertical Scroll (gapless webtoon option, wide `0.02f..10f` strip aspect ratio support without clipping or side gaps, aspect-ratio caching across item recycling, throttled/settled scroll-offset persistence), Horizontal Pager (`RTL`/`LTR`), Double-Page Spreads (with cover offset), pinch/double-tap zoom (with unlocked vertical webtoon scrolling), screen dimmer, and volume-key paging.
- **GPU & RAM Safety:** Bounded decode sizes (`4096 px` max webtoon height, `2048 x 4096` cap on `ORIGINAL`), `allowHardware(false)` on Coil `ImageLoader` and reader requests, honest `UiLoadState.Loading` while resolving live chapters (no 24-page dummy flash), and direct streaming downloads to Coil `DiskCache`.

### 3. Unified Source Manager, LAN Support & Resilient Connectors
- **Room v5 Multi-Source Database:** 8 tables with explicit non-destructive migrations (`MIGRATION_1_2` through `MIGRATION_4_5`), `Local Storage` built-in connector, plus **MangaDex API**, **OPDS 1.2**, **Custom JSON Mapping**, **Authorized JSON**, and **HTML Selector** presets.
- **Form & Persistence Integrity:** Switching connector chips resets previous presets/MangaDex defaults/cookie flags cleanly, strict JSON & CSS selector syntax validation rejects invalid configs explicitly, duplicate `sourceId` checks prevent silent overwrites, and credential persistence failures never crash `SourceManagerViewModel`.
- **Self-Hosted LAN & CDN Interoperability:** Opt-in cleartext HTTP supports RFC1918 LAN servers (`http://192.168.x.x` Komga/Kavita/LANraragi) with origin-scoped `Authorization` and WebView cookies, while related CDN subdomains receive clean origin `Referer` headers without leaking credentials.
- **Honest Anti-Bot & Rate Limit Handling:** Eliminates HTTP 200 anti-bot false positives on pages embedding comment/login CAPTCHA widgets, classifies HTTP `429` as typed `SourceError.RateLimited` (parsing numeric and HTTP-date `Retry-After` headers), and identifies requests with `User-Agent: MangaFlow/1.2.0 (Android)` without browser UA spoofing.

### 4. Hardened Background Worker & In-App Browser
- **`LibraryUpdateWorker`:** Skips archived/removed/disabled sources, enforces inter-request delays and per-run batch limits, circuit-breaks failing sources, updates health states, and surfaces auth/block warnings instead of silently swallowing errors.
- **`InAppBrowserScreen`:** Runs fullscreen (bottom navigation bar hidden), disables third-party cookies (`setAcceptThirdPartyCookies(..., false)`), blocks `file://` and unsafe schemes, and restricts cookie forwarding to exact same-origin URLs when opted in.

### 5. Legal & Privacy Transparency
- Added [LICENSE](LICENSE) (Apache 2.0), [PRIVACY_POLICY.md](PRIVACY_POLICY.md), and [DISCLAIMER.md](DISCLAIMER.md).

---

## Verified Build Artifacts (`v1.2.0`)

- **Debug APK (Signed for development & testing):**
  `app/build/outputs/apk/debug/app-debug.apk` (`20,198,345` bytes / `19.3 MiB`)  
  SHA-256: `e11877698411c81ff55047e83ac2fc8180a7dcd1175434d00ee0830e185cf584`
- **Release APK (R8-minified & resource-shrunk, `assembleRelease`):**
  `app/build/outputs/apk/release/app-release-unsigned.apk` (`2,515,843` bytes / `2.4 MiB`)  
  SHA-256: `9999a0fbe5b6f41f097fb6a8e61e9ee94bfa41aef616a994879a7eb03066228f`

> **Release Signing Notice:** Public releases **must** use `assembleRelease` signed with a private release keystore (`MANGAFLOW_KEYSTORE_*` or `keystore.properties`). `releaseLocal` is debug-signed exclusively for local developer testing.
