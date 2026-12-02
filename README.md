# MangaFlow

![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20API%2026--35-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4)
[![Release](https://img.shields.io/badge/Release-v1.3.0-blue)](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.3.0)
![Tests](https://img.shields.io/badge/Tests-156%20Passed%20%7C%200%20Lint%20Errors-brightgreen)

**MangaFlow** adalah aplikasi pembaca manga dan komik Android yang ringan, mengutamakan mode **offline-first**, dan mendukung berbagai sumber baca. Kamu bisa membaca arsip komik lokal (`.cbz`/`.zip`/`.pdf`/folder gambar) sekaligus menelusuri katalog sumber bawaan (**MangaDex**), sumber web terbuka, maupun server LAN pribadi (Komga, Kavita, LANraragi) dengan **In-App Browser** bawaan.

---

## Download APK (v1.3.0)

Unduh APK rilis produksi resmi (**ditandatangani release keystore**) melalui halaman **[GitHub Releases v1.3.0](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.3.0)**:

- **Build Rilis R8 (`app-release-unsigned.apk`):** `2,564,995` bytes (`2.45 MiB`, optimasi R8 minification & resource shrinking — siap ditandatangani release keystore pribadi) • SHA-256 `e146e28f99138b28f766d3fd7c8c38f84b5fb8e389b9e77bbd25750fb750be7a`
- **Build Sideload Lokal (`app-releaseLocal.apk`):** `2,573,187` bytes (`2.45 MiB`, R8 shrunk + debug-signed khusus testing lokal di HP Android 8.0+) • SHA-256 `fdac5b04ee460980f7ee1ebbbb2498ed09f41facc71ff4eef251095fa65e748f`

> **Catatan Penting Keamanan Rilis:** Varian `releaseLocal` ditandatangani dengan **debug keystore** dan hanya ditujukan untuk pengujian atau *sideloading* lokal pengembang—bukan untuk distribusi rilis publik.

---

## Fitur Utama

- **Baca Komik, PDF & Webtoon Offline maupun Remote**
  Impor file `.cbz`, `.zip`, **`.pdf`** (berbasis native Android `PdfRenderer` dengan batas memori ramah HP kelas menengah `<= 1440 px` / `<= 4.5 MP`), atau folder gambar lewat Android SAF. Dilengkapi preset 1-tap **`Webtoon`** (strip vertikal tanpa celah, tanpa bingkai `Card`, anti-crop), mode `Single Page` frameless rata tengah tanpa loncatan saat tap tengah HUD, `Horizontal Pager` LTR/RTL, halaman ganda (*double-page*), zoom, dimmer layar, dan navigasi tombol volume.
- **Katalog Utama Per Source ala Kotatsu & Base Source Bawaan**
  Instalasi pertama otomatis menyiapkan **MangaDex (Official API v5)** lengkap dengan *rate limiter* proaktif (~4 req/dtk). Buka source langsung dari *Browse Sources* (Search) atau *Source Manager* untuk menjelajah grid cover **Popular / Latest**, pencarian dalam source, infinite scroll, dan 1-tap baca, dengan pembersihan otomatis cache browse > 7 hari.
- **Konektor Sumber Lengkap, Quick Setup 1-Tap & Server LAN**
  Mendukung **MangaDex API**, **OPDS 1.2** (Komga/Kavita), **Custom JSON**, **Authorized JSON**, dan **HTML Selector** (default `{baseUrl}/search?q={query}` & beranda `{baseUrl}`, atribut lazy-load diperluas, validasi CSS ketat, penanganan `HTTP 429` + `Retry-After`, serta dukungan subdomain CDN) dengan antarmuka **Quick Setup 1-Tap** dan *Advanced Settings* terlipat.
- **Transisi Layar Halus ala Kotatsu**
  Animasi navigasi terarah (~180–240 ms) dengan loading transisi tab singkat (~180 ms) serta `contentKey` anti-flicker pada daftar agar posisi scroll tetap stabil.
- **In-App Browser (`WebView`) Terisolasi**
  Tampil layar penuh tanpa bottom navigation bar, menonaktifkan third-party cookies (`setAcceptThirdPartyCookies(..., false)`), memblokir `file://`/skema berbahaya, dan hanya meneruskan session cookies *first-party* ke origin yang sama jika diizinkan per sumber.
- **Unduhan & Update Latar Belakang yang Aman**
  Antrean download offline via `WorkManager`, pemantauan *Watched Folders* (termasuk `.pdf`), notifikasi chapter baru (tanpa auto-download), serta worker update dengan identitas `User-Agent: MangaFlow/1.3.0 (Android)`, jeda permintaan, batas batch per sinkronisasi, melewati source yang diarsipkan, dan melaporkan error auth/blokir.
- **Koleksi, Riwayat & Backup Non-Destruktif**
  Multi-select library batch actions, filter status baca/unduhan, statistik membaca, dan backup/restore koleksi JSON tanpa menyertakan kredensial API maupun cookies.

---

## Cara Build Sendiri dari Source

Untuk rilis produksi publik, konfigurasikan keystore rilis dan jalankan **`assembleRelease`**. Varian **`releaseLocal`** hanya untuk *sideload* pengembangan lokal di perangkat sendiri.

| Varian APK | Lokasi File | Ukuran | Keterangan |
| --- | --- | --- | --- |
| **Release (Rilis Publik)** | `app/build/outputs/apk/release/app-release.apk` (`app-release-unsigned.apk` jika tanpa keystore) | **2.45 MiB** | R8 code & resource shrinking; wajib ditandatangani keystore rilis pribadi untuk distribusi |
| **Release Local (Dev Lokal Saja)** | `app/build/outputs/apk/releaseLocal/app-releaseLocal.apk` | **2.45 MiB** | R8 shrunk + **debug-signed** khusus testing lokal sendiri (jangan untuk rilis publik) |
| **Debug** | `app/build/outputs/apk/debug/app-debug.apk` | **19.4 MiB** | Untuk pengembangan & debugging |

```bash
# 1. Build APK release bertanda tangan keystore pribadi (untuk distribusi)
./gradlew assembleRelease --no-daemon

# 2. (Opsional, khusus testing lokal) Build releaseLocal debug-signed
./gradlew assembleReleaseLocal --no-daemon
adb install -r app/build/outputs/apk/releaseLocal/app-releaseLocal.apk

# 3. Jalankan seluruh unit test & pengecekan lint
./gradlew testDebugUnitTest --no-daemon
./gradlew lintDebug --no-daemon
```

> **Tips Instalasi:**
> - Jangan instal `app-release-unsigned.apk` secara langsung karena Android akan menolaknya (*"App not installed"*). Gunakan APK `release` yang sudah ditandatangani keystore rilis, atau `app-debug.apk` / `app-releaseLocal.apk` untuk pengujian lokal.
> - Jika di perangkat sudah terpasang versi lama dengan tanda tangan (*signature*) berbeda, **hapus instalasi lama terlebih dahulu** sebelum memasang APK baru.

---

## Keamanan, Privasi & Legal

- **Kredensial Terenkripsi:** API key dienkripsi memakai AES-GCM (`SourceCredentialStore`) dan otomatis dikecualikan dari ekspor backup JSON maupun Android Auto Backup.
- **Isolasi WebView & Jaringan:** `In-App Browser` memblokir `file://`, menonaktifkan third-party cookies, dan hanya berbagi session cookies ke origin HTTPS (atau LAN HTTP opt-in) yang sama. Pencocokan CDN lintas-subdomain hanya meneruskan header `Referer` origin tanpa membocorkan token/cookies.
- **Tanpa Spoofing atau Bypass Anti-Bot:** MangaFlow mengirim header jujur `User-Agent: MangaFlow/1.3.0 (Android)` dan tidak memalsukan browser `User-Agent` maupun melewati CAPTCHA/DRM.
- **Dokumen Legal & Kebijakan:**
  - [Lisensi (Apache 2.0)](LICENSE)
  - [Privacy Policy](PRIVACY_POLICY.md)
  - [Disclaimer & Tanggung Jawab Konten](DISCLAIMER.md)

---

## Detail Teknis & Riwayat Pengembangan

<details>
<summary><strong>Tech Stack, Struktur Build & Konfigurasi Signing</strong></summary>

- **Versi Aplikasi:** `1.3.0` (`versionCode = 130`)
- **Bahasa & UI:** Kotlin `2.0.21` (JVM 17), Jetpack Compose BOM `2024.10.01`, Material 3, Navigation Compose `2.8.4`
- **Database & Penyimpanan:** Room `2.6.1` (Skema v1–v5 dengan migrasi non-destruktif di `app/schemas/`), Android Storage Access Framework (`documentfile:1.0.1`), `CbzRandomAccess`, Android native `PdfRenderer` (`PdfDocumentHelper`)
- **Jaringan & Background:** `WorkManager` `2.9.1`, `Jsoup` `1.18.3`, Coil `2.7.0`, Kotlinx Serialization `1.7.3`, `ProfileInstaller` `1.4.1` (tidak menyertakan custom app Baseline Profile)
- **Target SDK:** `minSdk = 26` (Android 8.0) • `compileSdk = 35` • `targetSdk = 35` (Android 15)
- **Pengujian:** JUnit 4, Robolectric `4.14.1` (Native Skia), Compose UI Test, Room & WorkManager Testing (**39 suite / 156 test lulus**, **0 lint error**)

**Signed Production Release:**
Buat file lokal `keystore.properties` (sudah diabaikan `.gitignore`) atau atur variabel lingkungan `MANGAFLOW_KEYSTORE_PATH`, `MANGAFLOW_KEYSTORE_PASSWORD`, `MANGAFLOW_KEY_ALIAS`, dan `MANGAFLOW_KEY_PASSWORD`, lalu jalankan:

```bash
./gradlew assembleRelease --no-daemon
```

</details>

<details>
<summary><strong>Ringkasan Tahapan Pengembangan (Phase 0–15, v1.2.0 & v1.3.0)</strong></summary>

| Tahap | Fokus Pengembangan | Status |
| --- | --- | --- |
| **Phase 0–2** | Fondasi proyek Gradle, tema Material 3, dan kerangka navigasi UI | Selesai |
| **Phase 3–4** | Database multi-sumber Room & impor arsip lokal `.cbz`/`.zip`/gambar via SAF | Selesai |
| **Phase 5–6** | Mesin pembaca komik (Vertical/Pager/Zoom) & arsitektur konektor sumber modular | Selesai |
| **Phase 7–9** | Pencarian terpadu, Source Manager, antrean download offline, backup JSON, statistik & audit QA | Selesai |
| **Phase 10–11** | Proteksi jaringan (anti-SSRF/redirect downgrade), enkripsi API key AES-GCM & persistensi sumber | Selesai |
| **Phase 12–13** | Unduhan background `WorkManager`, random-access CBZ cepat, mode spread sampul & kontrol tombol volume | Selesai |
| **Phase 14** | Multi-select library batch actions, filter detail chapter, & pembersihan riwayat baca | Selesai |
| **Phase 15** | Konektor MangaDex/OPDS/JSON/HTML Preset, `In-App Browser` + cookie bridge, & Room v5 sinkronisasi otomatis | Selesai |
| **v1.2.0 (Hardening A–C)** | Perbaikan form & validasi Source Manager, dukungan server LAN HTTP auth/cookie, perbaikan webtoon strip/CDN streaming/scroll/selector/anti-bot 429, hardening Worker & Browser cookies, dokumentasi & legal | Selesai |
| **v1.3.0 (PDF, Webtoon & Kotatsu UX)** | Dukungan lokal `.pdf` (`PdfRenderer <=1440px`), preset 1-tap Webtoon & perbaikan Single Page / tap tengah HUD, transisi Kotatsu, katalog utama source (`SourceCatalogScreen`) + GC cache browse, bootstrap MangaDex + rate limiter + Quick Setup 1-tap, default HTML `{baseUrl}/search?q={query}` | Selesai |

</details>
