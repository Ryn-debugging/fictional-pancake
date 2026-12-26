# Pokachi

![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20API%2026--35-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4)
[![Release](https://img.shields.io/badge/Release-v1.5.0-blue)](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.5.0)
![Tests](https://img.shields.io/badge/Tests-Regression%20Verified-brightgreen)

**Pikochi** is a lightweight, **offline-first** Android manga and comic reader that supports multiple reading sources. Read local comic archives (`.cbz`/`.zip`/`.pdf`/image folders), browse the built-in **MangaDex** catalog, connect to private LAN servers (Komga, Kavita, LANraragi), and install **Mihon / Tachiyomi-compatible external extensions (`extensions-lib` 1.3–1.5 & `tachiyomix` 1.6)** from repositories of your own choice.

---

## Download APK (v1.5.0)

Download the signed production APK from **[GitHub Releases v1.5.0](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.5.0)**.

- **Pikochi v1.5.0 Release APK:** `Pikochi-v1.5.0-release.apk`
- Package: `com.mangaflow.app`
- Version: `1.5.0` (`versionCode = 150`)
- SHA-256: `532b484a619d5c50bfd89dbd23f03c7e129b29057b6b8d795a443d87bf118c97`
- Signature: Permanent Pikochi production release certificate (RSA 4096-bit).

> **Release Security Note:** The production APK is signed with a dedicated release keystore. Keep the keystore and its configuration backed up securely. Every future release must use the same signing key to preserve in-place app updates.

> **Upgrade Notice:** MangaFlow v1.4.9 uses a different signing certificate. Existing users must export a JSON backup, uninstall the old app, install Pikochi v1.5.0, then use Restore & Merge to recover their data.

---

## Key Features

- **Mihon / TachiyomiX 1.6 Compatible External Extensions Host (Neutral & Trust-Gated)**
  - Supports `extensions-lib` 1.3–1.5 and `tachiyomix` 1.6 (Mihon v0.20+ / Keiyoushi `KeiSource`) extensions, including `getMangaUpdate`, `getHomeUrl`, `memo`, `tachiyomix.*` manifest metadata, OkHttp 5.3.2 (`CompressionInterceptor`, Brotli, Zstd), and `kotlinx-serialization` 1.9.0 (+ Protobuf).
  - Supports TachiyomiX JSON object, Protobuf (`index.pb` / gzipped), `extensionListUrl`, and legacy `index.min.json` repository formats.
  - **Neutral by default:** the built-in extension repository list is strictly empty (no hardcoded third-party repository URLs).
  - **Strict security:** explicit SHA-256 certificate verification before loading APK bytecode (Untrusted → Trust), global Safe Mode, automatic disable after repeated crashes, NSFW filter OFF by default, and image loading routed through `HttpSource.client` / `imageRequest`.

- **Offline & Remote Comic, PDF & Webtoon Reader**
  - Import `.cbz`, `.zip`, `.pdf` (powered by native Android `PdfRenderer` with mid-range friendly memory limits `<= 1440 px` / `<= 4.5 MP`), or image folders via Android SAF.
  - Includes a 1-tap Webtoon preset, centered frameless Single Page mode, Horizontal Pager LTR/RTL, double-page spread, zoom, screen dimmer, and volume-key navigation.

- **Kotatsu-Style Per-Source Catalog & Built-in Base Source**
  - First launch automatically sets up MangaDex (Official API v5) with a proactive rate limiter (~4 req/s).
  - Browse Popular / Latest cover grids, search within sources, infinite scroll, and read in one tap.
  - Automatic cleanup of browse caches older than 7 days.

- **Full Source Connectors, 1-Tap Quick Setup & LAN Servers**
  - Supports MangaDex API, OPDS 1.2 (Komga/Kavita), Custom JSON, Authorized JSON, HTML Selector, and External Extensions.
  - Includes 1-Tap Quick Setup UI and collapsible Advanced Settings.

- **Isolated In-App Browser (`WebView`) & Bidirectional Cookie Sync**
  - Fullscreen view without bottom navigation.
  - Disables third-party cookies, blocks `file://` and unsafe schemes, and synchronizes first-party verification cookies between `WebView`, `CookieManager`, and `AndroidCookieJar`.

- **Safe Background Downloads & Library Updates**
  - Offline download queue via `WorkManager`.
  - Watched Folders monitoring, new chapter notifications, and background update workers with request pacing, batch limits, and clear authentication/block error reporting.

- **Library, History & Non-Destructive Backup**
  - Multi-select library batch actions, read/download status filters, reading statistics, and JSON library backup/restore that excludes API credentials and session cookies.

- **Pikochi UI Redesign**
  - Updated visual identity and application branding.
  - Redesigned Home, Library, Search, Extensions, Manga Detail, Settings, and Reader HUD.
  - Reading statistics improvements with separated collection and reading activity data.
  - Developer preview showcase isolated from real user data and hidden in release builds.

---

## Building from Source

For public production releases, configure your permanent release keystore and run:

```bash
./gradlew assembleRelease --no-daemon
```

Optional local development build:

```bash
./gradlew assembleReleaseLocal --no-daemon
adb install -r app/build/outputs/apk/releaseLocal/app-releaseLocal.apk
```

Run tests and lint:

```bash
./gradlew testDebugUnitTest --no-daemon
./gradlew lintDebug --no-daemon
```

| APK Variant | Output Path | Notes |
|---|---|---|
| **Release (Public)** | `app/build/outputs/apk/release/app-release.apk` | R8 minified and signed with permanent production keystore |
| **Release Local** | `app/build/outputs/apk/releaseLocal/app-releaseLocal.apk` | Debug-signed local testing build |
| **Debug** | `app/build/outputs/apk/debug/app-debug.apk` | Development and debugging |

> **Installation Tips:**
> - Do not install `*-release-unsigned.apk` directly.
> - Use a signed production release APK or `releaseLocal` for local testing.
> - If an older version signed with a different certificate is installed, uninstall it first after exporting your backup.

---

## Security, Privacy & Legal

- **Encrypted Credentials:** API keys are encrypted using AES-GCM (`SourceCredentialStore`) and excluded from JSON backups and Android Auto Backup.
- **WebView & Network Isolation:** In-App Browser blocks `file://`, disables third-party cookies, and only shares first-party session cookies with matching HTTPS origins (or opt-in LAN HTTP).
- **Extension Neutrality & Trust Gate:** No bundled third-party repositories or extensions. Extension APKs are restricted to public HTTPS, a 32 MiB size cap, SHA-256 certificate verification, and explicit user approval before bytecode is loaded.
- **No Spoofing or Anti-Bot Bypass:** The application does not spoof browser fingerprints or automatically bypass CAPTCHA/DRM.

**Legal & Policy Documents:**
- [License (Apache 2.0)](LICENSE)
- [Changelog](CHANGELOG.md)
- [Privacy Policy](PRIVACY_POLICY.md)
- [Disclaimer & Content Responsibility](DISCLAIMER.md)

---

## Technical Details & Development History

<details>
<summary><strong>Tech Stack, Build Structure & Signing Configuration</strong></summary>

- **App Version:** `1.5.0` (`versionCode = 150`)
- **Application ID:** `com.mangaflow.app` (intentionally unchanged for application identity compatibility)
- **Language & UI:** Kotlin `2.2.21` (JVM 17), Jetpack Compose, Material 3
- **Database & Storage:** Room `2.7.2` (schema v1–v5), Android Storage Access Framework
- **Networking & Extensions:** OkHttp `5.3.2`, Brotli, Zstd, RxJava 1 compatibility, Kotlinx Serialization JSON + Protobuf
- **Target SDK:** `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`
- **Signing:** Permanent PKCS12 release keystore, RSA 4096-bit.

**Production signing requirements:**

Create a local `keystore.properties` file (ignored by `.gitignore`) or configure the environment variables used by the Gradle signing configuration.

```bash
./gradlew assembleRelease --no-daemon
```

**Important:** Back up the release keystore and its configuration in at least two secure locations. Never commit keystore files, passwords, or private keys to Git.

</details>

<details>
<summary><strong>Development Milestones</strong></summary>

| Stage | Development Focus | Status |
|---|---|---|
| Phase 0–2 | Gradle foundation, Material 3 theme, navigation scaffold | Done |
| Phase 3–4 | Multi-source Room database and local archive import | Done |
| Phase 5–6 | Comic reader engine and modular source connectors | Done |
| Phase 7–9 | Unified search, downloads, backup, statistics and QA | Done |
| Phase 10–11 | Network hardening, AES-GCM credential encryption | Done |
| Phase 12–13 | Background downloads, CBZ random access, PDF and Webtoon UX | Done |
| Phase 14 | Library batch actions and reading history cleanup | Done |
| Phase 15 | MangaDex/OPDS/JSON/HTML connectors, browser cookie bridge, Room v5 sync | Done |
| v1.4.0–v1.4.9 | External extensions, TachiyomiX compatibility, Cloudflare and cookie synchronization | Done |
| **v1.5.0** | **Pikochi rebranding, redesigned UI, reading statistics improvements, preview showcase isolation, regression QA and signed production build** | **Done** |

</details>

---

## Project

**Pikochi** — an offline-first manga and comic reader for Android.

[GitHub Repository](https://github.com/Ryn-debugging/fictional-pancake) · [Latest Release](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.5.0)
