# MangaFlow

![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20API%2026--35-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4)
[![Release](https://img.shields.io/badge/Release-v1.4.9-blue)](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.4.9)
![Tests](https://img.shields.io/badge/Tests-187%20Passed%20%7C%200%20Lint%20Errors-brightgreen)

**MangaFlow** is a lightweight, **offline-first** Android manga and comic reader that supports multiple reading sources. You can read local comic archives (`.cbz`/`.zip`/`.pdf`/image folders), browse the built-in **MangaDex** catalog, connect to private LAN servers (Komga, Kavita, LANraragi), and install **Mihon / Tachiyomi-compatible external extensions (`extensions-lib` 1.3–1.5 & `tachiyomix` 1.6)** from repositories of your own choice.

---

## Download APK (v1.4.9)

Download the APK from **[GitHub Releases v1.4.9](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.4.9)**:

- **Local Sideload Build (`MangaFlow-v1.4.9-releaseLocal.apk`):** `8,084,430` bytes (`7.71 MiB`, R8 shrunk + debug-signed — **ready to install directly on Android 8.0+ devices**) • SHA-256 `4c04a5aa30bfbbbd4eef822fc5a3e3b102853a88e9a1d64a20ac3462b91554e0`
- **Unsigned R8 Release Build (`MangaFlow-v1.4.9-release-unsigned.apk`):** `8,072,142` bytes (`7.70 MiB`, R8 minification & resource shrinking — ready to be signed with your private release keystore) • SHA-256 `38be174d67e1db7ce3eb69a88ed25ace3ab167e9d870b20f306b164db6ea5137`

> **Release Security Note:** The `releaseLocal` variant is signed with a **debug keystore** and is intended for local testing or sideloading only—not for public app store distribution.

---

## Key Features

- **Mihon / TachiyomiX 1.6 Compatible External Extensions Host (Neutral & Trust-Gated)**
  - Supports **`extensions-lib` 1.3–1.5** and **`tachiyomix` 1.6** (Mihon v0.20+ / Keiyoushi `KeiSource`) extensions, including `getMangaUpdate`, `getHomeUrl`, `memo`, `tachiyomix.*` manifest metadata, OkHttp 5.3.2 (`CompressionInterceptor`, Brotli, Zstd), and `kotlinx-serialization` 1.9.0 (+ Protobuf).
  - Supports **TachiyomiX JSON object**, **Protobuf (`index.pb` / gzipped)**, `extensionListUrl`, and legacy **`index.min.json` (JSON array)** repository formats.
  - **Neutral by default:** the built-in extension repository list is strictly empty (no hardcoded third-party repository URLs).
  - **Strict security:** explicit SHA-256 certificate verification before loading APK bytecode (*Untrusted → Trust*), global *Safe Mode*, automatic disable after repeated crashes, NSFW filter OFF by default, and image loading routed through `HttpSource.client` / `imageRequest`.
- **Offline & Remote Comic, PDF & Webtoon Reader**
  Import `.cbz`, `.zip`, **`.pdf`** (powered by native Android `PdfRenderer` with mid-range friendly memory limits `<= 1440 px` / `<= 4.5 MP`), or image folders via Android SAF. Includes a 1-tap **`Webtoon`** preset (gapless vertical strip, frameless, anti-crop), centered frameless `Single Page` mode without HUD jump on center tap, `Horizontal Pager` LTR/RTL, double-page spread, zoom, screen dimmer, and volume-key navigation.
- **Kotatsu-Style Per-Source Catalog & Built-in Base Source**
  First launch automatically sets up **MangaDex (Official API v5)** with a proactive rate limiter (~4 req/s). Open any source from *Browse Sources* (Search), *Source Manager*, or *Extensions* to browse **Popular / Latest** cover grids, search within the source, infinite scroll, and read in 1 tap, with automatic cleanup of browse caches older than 7 days.
- **Full Source Connectors, 1-Tap Quick Setup & LAN Servers**
  Supports **MangaDex API**, **OPDS 1.2** (Komga/Kavita), **Custom JSON**, **Authorized JSON**, **HTML Selector**, and **External Extensions** with a **1-Tap Quick Setup** UI and collapsible *Advanced Settings*.
- **Isolated In-App Browser (`WebView`) & Bidirectional Cookie Sync**
  Fullscreen view without the bottom navigation bar, disables third-party cookies (`setAcceptThirdPartyCookies(..., false)`), blocks `file://` and unsafe schemes, and synchronizes first-party verification cookies bidirectionally between `WebView`, `CookieManager`, and `AndroidCookieJar` with single-refresh completion handling.
- **Safe Background Downloads & Library Updates**
  Offline download queue via `WorkManager`, *Watched Folders* monitoring (including `.pdf`), new chapter notifications (without auto-download), and background update workers with honest `User-Agent: MangaFlow/1.4.9 (Android)`, request pacing, batch limits, skipped archived sources, and clear auth/block error reporting.
- **Library, History & Non-Destructive Backup**
  Multi-select library batch actions, read/download status filters, reading statistics, and JSON library backup/restore that excludes API credentials and session cookies.

---

## Building from Source

For public production releases, configure a release keystore and run **`assembleRelease`**. The **`releaseLocal`** variant is intended only for local development sideloading on your own device.

| APK Variant | Output Path | Size (v1.4.9) | Notes |
| --- | --- | --- | --- |
| **Release (Public)** | `app/build/outputs/apk/release/app-release.apk` (`app-release-unsigned.apk` without keystore) | **7.70 MiB** | R8 code & resource shrinking; must be signed with your private release keystore for distribution |
| **Release Local (Local Dev Only)** | `app/build/outputs/apk/releaseLocal/app-releaseLocal.apk` | **7.71 MiB** | R8 shrunk + **debug-signed** for local testing only (do not use for public release) |
| **Debug** | `app/build/outputs/apk/debug/app-debug.apk` | ~22 MiB | For development & debugging |

```bash
# 1. Build a release APK signed with your private keystore (for distribution)
./gradlew assembleRelease --no-daemon

# 2. (Optional, local testing only) Build debug-signed releaseLocal
./gradlew assembleReleaseLocal --no-daemon
adb install -r app/build/outputs/apk/releaseLocal/app-releaseLocal.apk

# 3. Run the full unit test suite & lint checks
./gradlew testDebugUnitTest --no-daemon
./gradlew lintDebug --no-daemon
```

> **Installation Tips:**
> - Do not install `*-release-unsigned.apk` directly—Android will reject it (*"App not installed"*). Use a signed `release` APK or `*-releaseLocal.apk` for local testing.
> - If an older version signed with a different certificate is already installed on your device, **uninstall the old version first** before installing the new APK.

---

## Security, Privacy & Legal

- **Encrypted Credentials:** API keys are encrypted using AES-GCM (`SourceCredentialStore`) and are automatically excluded from JSON backups and Android Auto Backup.
- **WebView & Network Isolation:** `In-App Browser` blocks `file://`, disables third-party cookies, and only shares first-party session cookies with the matching HTTPS origin (or opt-in LAN HTTP). Cross-subdomain CDN requests only forward the origin `Referer` header without leaking tokens or cookies.
- **Extension Neutrality & Trust Gate:** MangaFlow does not bundle any third-party repositories or extensions. Extension APKs are restricted to public HTTPS, ≤ 32 MiB size cap, SHA-256 certificate verification, and explicit user approval before bytecode is loaded.
- **No Spoofing or Anti-Bot Bypass:** MangaFlow sends honest headers (`User-Agent: MangaFlow/1.4.9 (Android)` for built-in transports and the device's real WebView UA for extension sessions) and never spoofs browser fingerprints or automatically bypasses CAPTCHA/DRM.
- **Legal & Policy Documents:**
  - [License (Apache 2.0)](LICENSE)
  - [Changelog](CHANGELOG.md)
  - [Privacy Policy](PRIVACY_POLICY.md)
  - [Disclaimer & Content Responsibility](DISCLAIMER.md)

---

## Technical Details & Development History

<details>
<summary><strong>Tech Stack, Build Structure & Signing Configuration</strong></summary>

- **App Version:** `1.4.9` (`versionCode = 149`)
- **Language & UI:** Kotlin `2.2.21` (JVM 17, `-Xjvm-default=all-compatibility`), Jetpack Compose BOM `2024.10.01`, Material 3, Navigation Compose `2.8.4`
- **Database & Storage:** Room `2.7.2` (Schema v1–v5 with non-destructive migrations in `app/schemas/`), Android Storage Access Framework (`documentfile:1.0.1`), `CbzRandomAccess`, Android native `PdfRenderer` (`PdfDocumentHelper`)
- **Networking, Extensions & Background:** OkHttp `5.3.2` + Brotli + Zstd + DoH, RxJava 1 (extension compatibility), `WorkManager` `2.9.1`, `Jsoup` `1.18.3`, Coil `2.7.0`, Kotlinx Serialization JSON + Okio + Protobuf `1.9.0`, `ProfileInstaller` `1.4.1`
- **Target SDK:** `minSdk = 26` (Android 8.0) • `compileSdk = 35` • `targetSdk = 35` (Android 15)
- **Testing:** JUnit 4, Robolectric `4.14.1` (Native Skia), Compose UI Test, Room & WorkManager Testing (**43 suites / 187 tests passed**, **0 lint errors**)

**Signed Production Release:**
Create a local `keystore.properties` file (ignored by `.gitignore`) or set the environment variables `MANGAFLOW_KEYSTORE_PATH`, `MANGAFLOW_KEYSTORE_PASSWORD`, `MANGAFLOW_KEY_ALIAS`, and `MANGAFLOW_KEY_PASSWORD`, then run:

```bash
./gradlew assembleRelease --no-daemon
```

</details>

<details>
<summary><strong>Development Milestones (Phase 0–15, v1.2.0 – v1.4.9)</strong></summary>

| Stage | Development Focus | Status |
| --- | --- | --- |
| **Phase 0–2** | Gradle project foundation, Material 3 theme, and UI navigation scaffold | Done |
| **Phase 3–4** | Multi-source Room database & local `.cbz`/`.zip`/image archive import via SAF | Done |
| **Phase 5–6** | Comic reader engine (Vertical/Pager/Zoom) & modular source connector architecture | Done |
| **Phase 7–9** | Unified search, Source Manager, offline download queue, JSON backup, statistics & QA audit | Done |
| **Phase 10–11** | Network hardening (anti-SSRF/redirect downgrade), AES-GCM API key encryption & source persistence | Done |
| **Phase 12–13** | `WorkManager` background downloads, fast random-access CBZ, cover spread mode & volume-key controls | Done |
| **Phase 14** | Multi-select library batch actions, chapter detail filters, & reading history cleanup | Done |
| **Phase 15** | MangaDex/OPDS/JSON/HTML Preset connectors, `In-App Browser` + cookie bridge, & Room v5 auto-sync | Done |
| **v1.2.0 (Hardening A–C)** | Source Manager validation fixes, LAN HTTP auth/cookie support, webtoon strip/CDN streaming/scroll/selector/429 fixes, Worker & Browser cookie hardening, docs & legal | Done |
| **v1.3.0 (PDF, Webtoon & Kotatsu UX)** | Local `.pdf` support (`PdfRenderer <=1440px`), 1-tap Webtoon preset & Single Page / center-tap HUD fixes, Kotatsu transitions, `SourceCatalogScreen` + browse cache GC, MangaDex bootstrap + rate limiter + 1-tap Quick Setup | Done |
| **v1.4.0 (External Extensions Host)** | Neutral external extension repos, Mihon/Tachiyomi-compatible shim (`Injekt`, `HttpSource`, `ParsedHttpSource`), trust-gated `ChildFirstPathClassLoader`, `PackageInstaller` APK installer, `ExtensionManager`, and `ExtensionsScreen` (Safe Mode, NSFW toggle, SHA-256 Trust) | Done |
| **v1.4.1 (R8 Startup Hotfix)** | Fixed R8 Full Mode startup crash in `ExtensionHostInjektBootstrap` (`ClassTypeReference` + ProGuard `TypeReference` keep rules) | Done |
| **v1.4.2 (TachiyomiX 1.6 & Index v2)** | `tachiyomix 1.6` extension support (`getMangaUpdate`, `getHomeUrl`, `memo`, `tachiyomix.*` manifest, API `1.3–1.6`), TachiyomiX JSON object & Protobuf (`index.pb`/gzip) index parsers, and error/empty-state UI fixes | Done |
| **v1.4.3 – v1.4.9 (Cookie Sync, Cloudflare & KeiSource v1.6.x)** | `AndroidCookieJar` in-memory overlay & bidirectional WebView cookie sync, Mihon-aligned `CloudflareInterceptor` + single-refresh completion token, red diagnostic error cards, OkHttp `5.3.2` (+ `okhttp-zstd`), Kotlin `2.2.21`, Room `2.7.2`, and `kotlinx-serialization` `1.9.0` (+ Protobuf) for full Keiyoushi `v1.6.x` compatibility | Done |

</details>
