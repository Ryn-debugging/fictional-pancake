# Pokachi

![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20API%2026--35-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4)
[![Release](https://img.shields.io/badge/Release-v1.5.0-blue)](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.5.0)
![Tests](https://img.shields.io/badge/Tests-Regression%20Verified-brightgreen)

**Pokachi** is a lightweight, **offline-first** Android manga, manhwa, and comic reader that supports multiple reading sources.

Read local comic archives (`.cbz`/`.zip`/`.pdf`/image folders), browse the built-in **MangaDex** catalog, connect to private LAN servers (Komga, Kavita, LANraragi), and install **Mihon / Tachiyomi-compatible external extensions (`extensions-lib` 1.3–1.5 & `tachiyomix` 1.6)** from repositories of your own choice.

---

## Download APK (v1.5.0)

Download the signed production APK from **[GitHub Releases v1.5.0](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.5.0)**.

- **Pokachi v1.5.0 Release APK:** `Pokachi-v1.5.0-release.apk`
- Package: `com.mangaflow.app`
- Version: `1.5.0` (`versionCode = 150`)
- SHA-256: `532b484a619d5c50bfd89dbd23f03c7e129b29057b6b8d795a443d87bf118c97`
- Signature: Permanent production release certificate (RSA 4096-bit).

> **Release Security Note:** The production APK is signed with a dedicated release keystore. Keep the keystore and its configuration backed up securely. Every future release must use the same signing key to preserve in-place app updates.

> **Upgrade Notice:** MangaFlow v1.4.9 uses a different signing certificate. Existing users must export a JSON backup, uninstall the old app, install Pokachi v1.5.0, then use Restore & Merge to recover their data.

---

## Key Features

- **Mihon / TachiyomiX 1.6 Compatible External Extensions Host**
  - Supports `extensions-lib` 1.3–1.5 and `tachiyomix` 1.6.
  - Supports TachiyomiX JSON object, Protobuf (`index.pb` / gzipped), `extensionListUrl`, and legacy `index.min.json` repository formats.
  - Neutral by default: no hardcoded third-party repository URLs.
  - SHA-256 certificate verification, Safe Mode, crash protection, and explicit extension trust approval.

- **Offline & Remote Comic, PDF & Webtoon Reader**
  - Import `.cbz`, `.zip`, `.pdf`, or image folders.
  - Native Android `PdfRenderer`.
  - Webtoon, Single Page, Horizontal Pager, zoom, screen dimmer, and volume-key navigation.

- **Built-in MangaDex Catalog**
  - MangaDex API v5.
  - Popular / Latest browsing, source search, infinite scroll, and browse cache cleanup.

- **Source Connectors & LAN Servers**
  - OPDS 1.2, Komga, Kavita, LANraragi, Custom JSON, Authorized JSON, HTML Selector, and External Extensions.

- **Isolated In-App Browser & Cookie Sync**
  - WebView isolation, third-party cookie restrictions, and first-party cookie synchronization.

- **Downloads & Library**
  - WorkManager background downloads.
  - Watched Folders, notifications, reading history, and JSON backup/restore.

- **Pokachi UI Redesign**
  - Redesigned Home, Library, Search, Extensions, Manga Detail, Settings, and Reader HUD.
  - Improved reading statistics.
  - Isolated developer preview showcase, disabled in production builds.

---

## Building from Source

For production releases, configure the permanent release keystore and run:

```bash
./gradlew assembleRelease --no-daemon
```

Run tests and lint:

```bash
./gradlew testDebugUnitTest --no-daemon
./gradlew lintDebug --no-daemon
```

| APK Variant | Output Path | Notes |
|---|---|---|
| **Release (Public)** | `app/build/outputs/apk/release/app-release.apk` | R8 minified and production-signed |
| **Release Local** | `app/build/outputs/apk/releaseLocal/app-releaseLocal.apk` | Debug-signed local testing |
| **Debug** | `app/build/outputs/apk/debug/app-debug.apk` | Development build |

---

## Security, Privacy & Legal

- API credentials encrypted using AES-GCM.
- Credentials and session cookies excluded from JSON backups.
- WebView blocks unsafe schemes and restricts third-party cookies.
- External extensions require SHA-256 certificate verification and explicit user approval.
- No automatic CAPTCHA or DRM bypass.

**Legal Documents:**
- [License (Apache 2.0)](LICENSE)
- [Changelog](CHANGELOG.md)
- [Privacy Policy](PRIVACY_POLICY.md)
- [Disclaimer & Content Responsibility](DISCLAIMER.md)

---

## Development Milestones

| Version | Development Focus | Status |
|---|---|---|
| v1.2.0 | Network hardening, Webtoon and source improvements | Done |
| v1.3.0 | PDF support, MangaDex catalog, Kotatsu-style browsing | Done |
| v1.4.0 | Mihon / Tachiyomi-compatible external extensions | Done |
| v1.4.1–v1.4.9 | R8, TachiyomiX, Cloudflare and cookie synchronization | Done |
| **v1.5.0** | **Pokachi rebranding, UI redesign, reading statistics improvements, preview showcase isolation and release QA** | **Done** |

---

## Project

**Pokachi** — an offline-first manga, manhwa, and comic reader for Android.

[GitHub Repository](https://github.com/Ryn-debugging/fictional-pancake) · [Latest Release](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.5.0)
