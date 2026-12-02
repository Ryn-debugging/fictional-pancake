# MangaFlow

![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20API%2026--35-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4)
[![Release](https://img.shields.io/badge/Release-v1.2.0-blue)](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.2.0)
![Tests](https://img.shields.io/badge/Tests-141%20Passed%20%7C%200%20Lint%20Errors-brightgreen)

**MangaFlow** adalah aplikasi pembaca manga dan komik Android yang ringan, mengutamakan mode **offline-first**, dan mendukung berbagai sumber baca. Kamu bisa membaca arsip komik lokal (`.cbz`/`.zip`/folder gambar) sekaligus menelusuri sumber web terbuka maupun server LAN pribadi (Komga, Kavita, LANraragi) dengan **In-App Browser** bawaan.

---

## Download APK (v1.2.0)

Unduh APK rilis produksi resmi (**ditandatangani release keystore**) melalui halaman **[GitHub Releases v1.2.0](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.2.0)**:

- **File APK Rilis Publik:** `MangaFlow-v1.2.0-release.apk` (**~2.4 MB**, optimasi R8 minification & resource shrinking, langsung bisa diinstal di Android 8.0+)
- **Build Hasil CI/VM Lokal (`app-release-unsigned.apk`):** `2,515,843` bytes (`2.4 MB`) • SHA-256 `9999a0fbe5b6f41f097fb6a8e61e9ee94bfa41aef616a994879a7eb03066228f`

> **Catatan Penting Keamanan Rilis:** Varian `releaseLocal` ditandatangani dengan **debug keystore** dan hanya ditujukan untuk pengujian atau *sideloading* lokal pengembang—bukan untuk distribusi rilis publik.

---

## Fitur Utama

- **Baca Komik & Webtoon Offline maupun Remote**
  Impor file `.cbz`, `.zip`, atau folder gambar lewat Android SAF, lengkap dengan reader mode vertikal tanpa celah (*webtoon gapless* mendukung rasio strip panjang hingga `0.02f` & batas decode `4096 px` aman GPU), LTR/RTL, halaman ganda (*double-page*), zoom (tetap bisa scroll vertikal), dimmer layar, dan navigasi tombol volume.
- **Konektor Sumber Lengkap + Server LAN**
  Mendukung **MangaDex API**, **OPDS 1.2** (Komga/Kavita), **Custom JSON**, **Authorized JSON**, dan **HTML Selector** (atribut lazy-load diperluas: `data-src|data-lazy-src|data-original|data-url|src`, validasi CSS ketat, penanganan `HTTP 429` + `Retry-After`, serta dukungan subdomain CDN).
- **In-App Browser (`WebView`) Terisolasi**
  Tampil layar penuh tanpa bottom navigation bar, menonaktifkan third-party cookies (`setAcceptThirdPartyCookies(..., false)`), memblokir `file://`/skema berbahaya, dan hanya meneruskan session cookies *first-party* ke origin yang sama jika diizinkan per sumber.
- **Unduhan & Update Latar Belakang yang Aman**
  Antrean download offline via `WorkManager`, pemantauan *Watched Folders*, notifikasi chapter baru (tanpa auto-download), serta worker update dengan identitas `User-Agent: MangaFlow/1.2.0 (Android)`, jeda permintaan, batas batch per sinkronisasi, melewati source yang diarsipkan, dan melaporkan error auth/blokir.
- **Koleksi, Riwayat & Backup Non-Destruktif**
  Multi-select library batch actions, filter status baca/unduhan, statistik membaca, dan backup/restore koleksi JSON tanpa menyertakan kredensial API maupun cookies.

---

## Cara Build Sendiri dari Source

Untuk rilis produksi publik, konfigurasikan keystore rilis dan jalankan **`assembleRelease`**. Varian **`releaseLocal`** hanya untuk *sideload* pengembangan lokal di perangkat sendiri.

| Varian APK | Lokasi File | Ukuran | Keterangan |
| --- | --- | --- | --- |
| **Release (Rilis Publik)** | `app/build/outputs/apk/release/app-release.apk` (`app-release-unsigned.apk` jika tanpa keystore) | **2.4 MB** | R8 code & resource shrinking; wajib ditandatangani keystore rilis pribadi untuk distribusi |
| **Release Local (Dev Lokal Saja)** | `app/build/outputs/apk/releaseLocal/app-releaseLocal.apk` | **~2.4 MB** | R8 shrunk + **debug-signed** khusus testing lokal sendiri (jangan untuk rilis publik) |
| **Debug** | `app/build/outputs/apk/debug/app-debug.apk` | **19.3 MiB** | Untuk pengembangan & debugging |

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
- **Tanpa Spoofing atau Bypass Anti-Bot:** MangaFlow mengirim header jujur `User-Agent: MangaFlow/1.2.0 (Android)` dan tidak memalsukan browser `User-Agent` maupun melewati CAPTCHA/DRM.
- **Dokumen Legal & Kebijakan:**
  - [Lisensi (Apache 2.0)](LICENSE)
  - [Privacy Policy](PRIVACY_POLICY.md)
  - [Disclaimer & Tanggung Jawab Konten](DISCLAIMER.md)

---

## Detail Teknis & Riwayat Pengembangan

<details>
<summary><strong>Tech Stack, Struktur Build & Konfigurasi Signing</strong></summary>

- **Versi Aplikasi:** `1.2.0` (`versionCode = 120`)
- **Bahasa & UI:** Kotlin `2.0.21` (JVM 17), Jetpack Compose BOM `2024.10.01`, Material 3, Navigation Compose `2.8.4`
- **Database & Penyimpanan:** Room `2.6.1` (Skema v1–v5 dengan migrasi non-destruktif di `app/schemas/`), Android Storage Access Framework (`documentfile:1.0.1`), `CbzRandomAccess`
- **Jaringan & Background:** `WorkManager` `2.9.1`, `Jsoup` `1.18.3`, Coil `2.7.0`, Kotlinx Serialization `1.7.3`, `ProfileInstaller` `1.4.1` (tidak menyertakan custom app Baseline Profile)
- **Target SDK:** `minSdk = 26` (Android 8.0) • `compileSdk = 35` • `targetSdk = 35` (Android 15)
- **Pengujian:** JUnit 4, Robolectric `4.14.1` (Native Skia), Compose UI Test, Room & WorkManager Testing (**37 suite / 141 test lulus**, **0 lint error**)

**Signed Production Release:**
Buat file lokal `keystore.properties` (sudah diabaikan `.gitignore`) atau atur variabel lingkungan `MANGAFLOW_KEYSTORE_PATH`, `MANGAFLOW_KEYSTORE_PASSWORD`, `MANGAFLOW_KEYSTORE_ALIAS`, dan `MANGAFLOW_KEY_PASSWORD`, lalu jalankan:

```bash
./gradlew assembleRelease --no-daemon
```

</details>

<details>
<summary><strong>Ringkasan Tahapan Pengembangan (Phase 0–15 & v1.2.0)</strong></summary>

| Tahap | Fokus Pengembangan | Status |
| --- | --- | --- |
| **Phase 0–2** | Fondasi proyek Gradle, tema Material 3, dan kerangka navigasi UI | Selesai |
| **Phase 3–4** | Database multi-sumber Room & impor arsip lokal `.cbz`/`.zip`/gambar via SAF | Selesai |
| **Phase 5–6** | Mesin pembaca komik (Vertical/Pager/Zoom) & arsitektur konektor sumber modular | Selesai |
| **Phase 7–9** | Pencarian terpadu, Source Manager, antrean download offline, backup JSON, statistik & audit QA | Selesai |
| **Phase 10–11** | Proteksi jaringan (anti-SSRF/redirect downgrade), enkripsi API key AES-GCM & persistensi sumber | Selesai |
| **Phase 12–13** | Unduhan background `WorkManager`, random-access CBZ cepat, mode spread sampul & kontrol tombol volume | Selesai |
| **Phase 14** | Multi-select batch actions Library, filter detail chapter, & pembersihan riwayat baca | Selesai |
| **Phase 15** | Konektor MangaDex/OPDS/JSON/HTML Preset, `In-App Browser` + cookie bridge, & Room v5 sinkronisasi otomatis | Selesai |
| **v1.2.0 (Hardening A–C)** | Perbaikan form & validasi Source Manager, dukungan server LAN HTTP auth/cookie, perbaikan webtoon strip/CDN streaming/scroll/selector/anti-bot 429, hardening Worker & Browser cookies, dokumentasi & legal | Selesai |

</details>
