# MangaFlow Privacy Policy

**Effective Date:** 2026-12-02  
**Application:** MangaFlow (`com.mangaflow.app`, v1.2.0)

MangaFlow is built with an **offline-first, privacy-by-default** design. We do not operate central servers, telemetry pipelines, advertising SDKs, crash-reporting trackers, or user accounts.

---

## 1. Data Stored Locally on Your Device

All personal library and reading data stays strictly on your device under Android application storage:

- **Library, Chapters, Progress & History:** Stored in the local Room SQLite database (`mangaflow.db`).
- **Local Comic Archives & Watched Folders:** Accessed exclusively through user-granted Android Storage Access Framework (`SAF`) permissions (`OpenMultipleDocuments` / `OpenDocumentTree`). MangaFlow never requests broad device storage permissions (`READ_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE`).
- **Preferences & Search History:** Stored locally in JSON files (`user_preferences.json`, `search_history.json`) inside app-private `filesDir`.
- **Downloaded Chapters & Image Caches:** Stored inside app-private `filesDir/downloads/` and `cacheDir/image_cache/` and automatically excluded from Android Auto Backup (`backup_rules.xml`, `data_extraction_rules.xml`).
- **Source API Keys & Authorization Tokens:** Encrypted at rest using Android Keystore / AES-GCM (`SourceCredentialStore`) and excluded from exported JSON backups as well as Android cloud backups.

---

## 2. Network Requests & Third-Party Sources

MangaFlow makes network requests **only** to endpoints that you explicitly add, enable, or open:

- **Configured Remote Sources & Background Update Checks:** When enabled, MangaFlow sends standard HTTP GET requests with an honest application header (`User-Agent: MangaFlow/1.2.0 (Android)`). Authorization tokens are sent strictly to exact matching origins (`https://`, or opt-in private/LAN `http://`). Unauthenticated cross-subdomain image CDN requests receive only an origin `Referer` header without credentials or cookies.
- **In-App Browser (`WebView`) & Cookies:**
  - The built-in `In-App Browser` is interactive and visible to the user.
  - Third-party tracking cookies are **disabled** (`setAcceptThirdPartyCookies(..., false)`), and file/content/JS-local-file access is disabled.
  - Origin-scoped session cookies from Android `CookieManager` are attached to API/image requests only when you enable **"Use WebView Session Cookies"** for a specific source and only for exact same-origin URLs.
  - Clicking **Clear Site Cookies** inside the browser immediately removes session cookies for that site, and deleting or exporting backups never copies cookies.

---

## 3. Data Export, Deletion & User Control

- **Backups:** Exported JSON backups (`MangaFlowBackupPayload`) are written only where you choose via Android SAF and intentionally omit API keys and browser cookies.
- **Deletion:** You can clear downloads, thumbnail caches, search history, reading history, cookies, or unregister/purge remote sources directly inside the app, or uninstall MangaFlow to remove all app-private data.

---

## 4. No Telemetry or Third-Party Sharing

MangaFlow does **not** sell, rent, share, or transmit your reading habits, imported filenames, or source lists to the MangaFlow maintainers or any third-party analytics provider. Requests go solely between your device and the self-hosted or public servers you choose to configure.
