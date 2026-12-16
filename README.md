# MangaFlow

[![Android]](https://camo.githubusercontent.com/57b99d4063357d3ad520c79c7374624ac85d28660f660a1e2863386d8cc651d8/68747470733a2f2f696d672e736869656c64732e696f2f62616467652f416e64726f69642d382e3025324225323025374325323041504925323032362d2d33352d3344444338343f6c6f676f3d616e64726f6964266c6f676f436f6c6f723d7768697465) [![Kotlin]](https://camo.githubusercontent.com/d2b7a5c24914faefc38bdf481f783ed171b90cd40f5331b8f587247f7f2b1b8a/68747470733a2f2f696d672e736869656c64732e696f2f62616467652f4b6f746c696e2d322e322e32312d3746353246463f6c6f676f3d6b6f746c696e266c6f676f436f6c6f723d7768697465) [![Jetpack Compose]](https://camo.githubusercontent.com/55e03bcee65099bec25503193ab5e8f5974e0c18e93ec76d5b81d35f8dd15beb/68747470733a2f2f696d672e736869656c64732e696f2f62616467652f55492d4a65747061636b253230436f6d706f73652532302532422532304d6174657269616c253230332d343238354634) [![Release]](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.4.9) [![Tests]](https://camo.githubusercontent.com/37a37f008e33c2808102e5fc5dcda4cc959915e0765da85da2537a6ffa2e7088/68747470733a2f2f696d672e736869656c64732e696f2f62616467652f54657374732d313837253230506173736564253230253743253230302532304c696e742532304572726f72732d627269676874677265656e)

**MangaFlow** is a lightweight, offline-first Android manga and comic reader that supports a wide range of reading sources. You can read local comic archives (`.cbz` / `.zip` / `.pdf` / image folders), browse the built-in source catalog (**MangaDex**), connect to personal LAN servers (Komga, Kavita, LANraragi), and install external Mihon / Tachiyomi-compatible extensions (`extensions-lib` 1.3–1.5 & `tachiyomix` 1.6) from repositories of your choice.

## Download APK (v1.4.9)

Download the APK via the [GitHub Releases v1.4.9](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.4.9) page:

- **Local Sideload Build (`MangaFlow-v1.4.9-releaseLocal.apk`):** 8,084,430 bytes (7.71 MiB, R8 shrunk + debug-signed — *ready to install directly on Android 8.0+ devices*) • SHA-256 `4c04a5aa30bfbbbd4eef822fc5a3e3b102853a88e9a1d64a20ac3462b91554e0`
- **R8 Unsigned Release Build (`MangaFlow-v1.4.9-release-unsigned.apk`):** 8,072,142 bytes (7.70 MiB, R8 minification & resource shrinking — ready to be signed with a personal release keystore) • SHA-256 `38be174d67e1db7ce3eb69a88ed25ace3ab167e9d870b20f306b164db6ea5137`

*Important Release Security Note:* The `releaseLocal` variant is signed with a debug keystore and is intended for local testing or sideloading—not for public app store distribution.

## Key Features

- **Mihon / TachiyomiX 1.6 Compatible External Extension Host (Neutral & Trust-Gated)**
  - Supports `extensions-lib` 1.3–1.5 and `tachiyomix` 1.6 (Mihon v0.20+) extensions, including `getMangaUpdate`, `getHomeUrl`, `memo`, and `tachiyomix.*` manifest metadata APIs.
  - Supports **TachiyomiX JSON object**, **Protobuf (`index.pb` / gzipped)**, `extensionListUrl`, and legacy `index.min.json` (JSON array) repository formats.
  - **Neutral by default:** the built-in repository list is always empty (no hardcoded third-party repository URLs).
  - **Strict security:** explicit SHA-256 signature verification before loading APK bytecode (*Untrusted → Trust*), global Safe Mode, auto-disable on repeated extension crashes, NSFW filter OFF by default, and image loading via `HttpSource.client` / `imageRequest`.
- **Read Offline or Remote Comics, PDFs & Webtoons**
  - Import `.cbz`, `.zip`, `.pdf` (powered by native Android `PdfRenderer` with mid-range device-friendly memory limits `<= 1440 px` / `<= 4.5 MP`), or image folders via Android SAF.
  - Equipped with a 1-tap **Webtoon** preset (gapless vertical strip, borderless `Card`, anti-crop), centered frameless Single Page mode with no layout jumps when tapping the center HUD, LTR/RTL Horizontal Pager, double-page spread, zoom, screen dimmer, and volume key navigation.
- **Kotatsu-Style Per-Source Main Catalog & Built-in Base Source**
  - First-time installation automatically sets up **MangaDex (Official API v5)** complete with a proactive rate limiter (~4 req/s). Open sources directly from **Browse Sources** (Search), **Source Manager**, or **Extensions** to explore **Popular / Latest** cover grids, in-source search, infinite scroll, and 1-tap reading, with automatic cleanup of browse caches older than 7 days.
- **Comprehensive Source Connectors, 1-Tap Quick Setup & LAN Servers**
  - Supports **MangaDex API**, **OPDS 1.2** (Komga/Kavita), **Custom JSON**, **Authorized JSON**, **HTML Selector**, and **External Extensions** with a **1-Tap Quick Setup** interface and collapsible **Advanced Settings**.
- **Isolated In-App Browser (`WebView`)**
  - Displays full-screen without a bottom navigation bar, disables third-party cookies (`setAcceptThirdPartyCookies(..., false)`), blocks `file://` and dangerous schemes, and only forwards first-party session cookies to the same origin when permitted per source.
- **Safe Background Downloads & Updates**
  - Offline download queue via `WorkManager`, **Watched Folders** monitoring (including `.pdf`), new chapter notifications (without auto-download), and an update worker using an honest `User-Agent: MangaFlow/1.4.2 (Android)` header, request delays, per-sync batch limits, skipping archived sources, and reporting auth/block errors.
- **Collections, History & Non-Destructive Backup**
  - Multi-select library batch actions, read/download status filters, reading statistics, and JSON collection backup/restore excluding API credentials and cookies.

## Building from Source

For public production releases, configure a release keystore and run `assembleRelease`. The `releaseLocal` variant is strictly for local development sideloading on your own device.

| APK Variant | File Location | Size (v1.4.2) | Description |
| :--- | :--- | :--- | :--- |
| **Release (Public Release)** | `app/build/outputs/apk/release/app-release.apk` (`app-release-unsigned.apk` without keystore) | **4.72 MiB** | R8 code & resource shrinking; must be signed with a private release keystore for distribution |
| **Release Local (Local Dev Only)** | `app/build/outputs/apk/releaseLocal/app-releaseLocal.apk` | **4.73 MiB** | R8 shrunk + debug-signed strictly for personal local testing (do not distribute publicly) |
| **Debug** | `app/build/outputs/apk/debug/app-debug.apk` | ~20+ MiB | For development & debugging |

```bash
# 1. Build a release APK signed with a private keystore (for distribution)
./gradlew assembleRelease --no-daemon

# 2. (Optional, local testing only) Build debug-signed releaseLocal
./gradlew assembleReleaseLocal --no-daemon
adb install -r app/build/outputs/apk/releaseLocal/app-releaseLocal.apk

# 3. Run all unit tests & lint checks
./gradlew testDebugUnitTest --no-daemon
./gradlew lintDebug --no-daemon
