# MangaFlow

![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20API%2026--35-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4)
[![Release](https://img.shields.io/badge/Release-v1.4.9-blue)](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.4.9)
![Tests](https://img.shields.io/badge/Tests-187%20Passed%20%7C%200%20Lint%20Errors-brightgreen)

**MangaFlow** adalah aplikasi pembaca manga dan komik Android yang ringan, mengutamakan mode **offline-first**, dan mendukung berbagai sumber baca. Kamu bisa membaca arsip komik lokal (`.cbz`/`.zip`/`.pdf`/folder gambar), menelusuri katalog sumber bawaan (**MangaDex**), server LAN pribadi (Komga, Kavita, LANraragi), serta memasang **ekstensi eksternal kompatibel Mihon / Tachiyomi (`extensions-lib` 1.3–1.5 & `tachiyomix` 1.6)** dari repositori pilihanmu sendiri.

---

## Download APK (v1.4.9)

Unduh APK melalui halaman **[GitHub Releases v1.4.9](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.4.9)**:

- **Build Sideload Lokal (`MangaFlow-v1.4.9-releaseLocal.apk`):** `8,084,430` bytes (`7.71 MiB`, R8 shrunk + debug-signed — **langsung bisa dipasang di HP Android 8.0+**) • SHA-256 `4c04a5aa30bfbbbd4eef822fc5a3e3b102853a88e9a1d64a20ac3462b91554e0`
- **Build Rilis R8 Unsigned (`MangaFlow-v1.4.9-release-unsigned.apk`):** `8,072,142` bytes (`7.70 MiB`, optimasi R8 minification & resource shrinking — siap ditandatangani release keystore pribadi) • SHA-256 `38be174d67e1db7ce3eb69a88ed25ace3ab167e9d870b20f306b164db6ea5137`

> **Catatan Penting Keamanan Rilis:** Varian `releaseLocal` ditandatangani dengan **debug keystore** dan ditujukan untuk pengujian atau *sideloading* lokal—bukan untuk distribusi toko aplikasi publik.

---

## Fitur Utama

- **Host Ekstensi Eksternal Kompatibel Mihon / TachiyomiX 1.6 (Netral & Trust-Gated)**
  - Mendukung ekstensi **`extensions-lib` 1.3–1.5** dan **`tachiyomix` 1.6** (Mihon v0.20+), termasuk API `getMangaUpdate`, `getHomeUrl`, `memo`, dan metadata manifest `tachiyomix.*`.
  - Mendukung format repositori **TachiyomiX JSON object**, **Protobuf (`index.pb` / gzipped)**, `extensionListUrl`, maupun format lama **`index.min.json` (JSON array)**.
  - **Netral secara default:** daftar repositori bawaan selalu kosong (tidak ada URL repositori pihak ketiga yang di-hardcode).
  - **Keamanan ketat:** verifikasi tanda tangan SHA-256 eksplisit sebelum memuat bytecode APK (*Untrusted → Trust*), *global Safe Mode*, auto-disable saat ekstensi crash berulang, filter NSFW default OFF, dan pemuatan gambar melalui `HttpSource.client` / `imageRequest`.
- **Baca Komik, PDF & Webtoon Offline maupun Remote**
  Impor file `.cbz`, `.zip`, **`.pdf`** (berbasis native Android `PdfRenderer` dengan batas memori ramah HP kelas menengah `<= 1440 px` / `<= 4.5 MP`), atau folder gambar lewat Android SAF. Dilengkapi preset 1-tap **`Webtoon`** (strip vertikal tanpa celah, tanpa bingkai `Card`, anti-crop), mode `Single Page` frameless rata tengah tanpa loncatan saat tap tengah HUD, `Horizontal Pager` LTR/RTL, halaman ganda (*double-page*), zoom, dimmer layar, dan navigasi tombol volume.
- **Katalog Utama Per Source ala Kotatsu & Base Source Bawaan**
  Instalasi pertama otomatis menyiapkan **MangaDex (Official API v5)** lengkap dengan *rate limiter* proaktif (~4 req/dtk). Buka source langsung dari *Browse Sources* (Search), *Source Manager*, atau *Extensions* untuk menjelajah grid cover **Popular / Latest**, pencarian dalam source, infinite scroll, dan 1-tap baca, dengan pembersihan otomatis cache browse > 7 hari.
- **Konektor Sumber Lengkap, Quick Setup 1-Tap & Server LAN**
  Mendukung **MangaDex API**, **OPDS 1.2** (Komga/Kavita), **Custom JSON**, **Authorized JSON**, **HTML Selector**, dan **External Extensions** dengan antarmuka **Quick Setup 1-Tap** dan *Advanced Settings* terlipat.
- **In-App Browser (`WebView`) Terisolasi**
  Tampil layar penuh tanpa bottom navigation bar, menonaktifkan third-party cookies (`setAcceptThirdPartyCookies(..., false)`), memblokir `file://`/skema berbahaya, dan hanya meneruskan session cookies *first-party* ke origin yang sama jika diizinkan per sumber.
- **Unduhan & Update Latar Belakang yang Aman**
  Antrean download offline via `WorkManager`, pemantauan *Watched Folders* (termasuk `.pdf`), notifikasi chapter baru (tanpa auto-download), serta worker update dengan identitas `User-Agent: MangaFlow/1.4.2 (Android)`, jeda permintaan, batas batch per sinkronisasi, melewati source yang diarsipkan, dan melaporkan error auth/blokir.
- **Koleksi, Riwayat & Backup Non-Destruktif**
  Multi-select library batch actions, filter status baca/unduhan, statistik membaca, dan backup/restore koleksi JSON tanpa menyertakan kredensial API maupun cookies.

---

## Cara Build Sendiri dari Source

Untuk rilis produksi publik, konfigurasikan keystore rilis dan jalankan **`assembleRelease`**. Varian **`releaseLocal`** hanya untuk *sideload* pengembangan lokal di perangkat sendiri.

| Varian APK | Lokasi File | Ukuran (v1.4.2) | Keterangan |
| --- | --- | --- | --- |
| **Release (Rilis Publik)** | `app/build/outputs/apk/release/app-release.apk` (`app-release-unsigned.apk` jika tanpa keystore) | **4.72 MiB** | R8 code & resource shrinking; wajib ditandatangani keystore rilis pribadi untuk distribusi |
| **Release Local (Dev Lokal Saja)** | `app/build/outputs/apk/releaseLocal/app-releaseLocal.apk` | **4.73 MiB** | R8 shrunk + **debug-signed** khusus testing lokal sendiri (jangan untuk rilis publik) |
| **Debug** | `app/build/outputs/apk/debug/app-debug.apk` | ~20+ MiB | Untuk pengembangan & debugging |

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
> - Jangan instal `*-release-unsigned.apk` secara langsung karena Android akan menolaknya (*"App not installed"*). Gunakan APK `release` yang sudah ditandatangani keystore rilis, atau `*-releaseLocal.apk` untuk pengujian lokal.
> - Jika di perangkat sudah terpasang versi lama dengan tanda tangan (*signature*) berbeda, **hapus instalasi lama terlebih dahulu** sebelum memasang APK baru.

---

## Keamanan, Privasi & Legal

- **Kredensial Terenkripsi:** API key dienkripsi memakai AES-GCM (`SourceCredentialStore`) dan otomatis dikecualikan dari ekspor backup JSON maupun Android Auto Backup.
- **Isolasi WebView & Jaringan:** `In-App Browser` memblokir `file://`, menonaktifkan third-party cookies, dan hanya berbagi session cookies ke origin HTTPS (atau LAN HTTP opt-in) yang sama. Pencocokan CDN lintas-subdomain hanya meneruskan header `Referer` origin tanpa membocorkan token/cookies.
- **Netralitas & Trust Gate Ekstensi:** MangaFlow tidak menyertakan repositori atau ekstensi pihak ketiga. Semua APK ekstensi dibatasi HTTPS publik, ukuran ≤ 32 MiB, verifikasi sertifikat SHA-256, dan persetujuan eksplisit pengguna sebelum bytecode dimuat.
- **Tanpa Spoofing atau Bypass Anti-Bot:** MangaFlow mengirim header jujur `User-Agent: MangaFlow/1.4.2 (Android)` dan tidak memalsukan browser `User-Agent` maupun melewati CAPTCHA/DRM.
- **Dokumen Legal & Kebijakan:**
  - [Lisensi (Apache 2.0)](LICENSE)
  - [Changelog](CHANGELOG.md)
  - [Privacy Policy](PRIVACY_POLICY.md)
  - [Disclaimer & Tanggung Jawab Konten](DISCLAIMER.md)

---

## Detail Teknis & Riwayat Pengembangan

<details>
<summary><strong>Tech Stack, Struktur Build & Konfigurasi Signing</strong></summary>

- **Versi Aplikasi:** `1.4.9` (`versionCode = 149`)
- **Bahasa & UI:** Kotlin `2.2.21` (JVM 17, `-Xjvm-default=all-compatibility`), Jetpack Compose BOM `2024.10.01`, Material 3, Navigation Compose `2.8.4`
- **Database & Penyimpanan:** Room `2.7.2` (Skema v1–v5 dengan migrasi non-destruktif di `app/schemas/`), Android Storage Access Framework (`documentfile:1.0.1`), `CbzRandomAccess`, Android native `PdfRenderer` (`PdfDocumentHelper`)
- **Jaringan, Ekstensi & Background:** OkHttp `5.3.2` + Brotli + Zstd + DoH, RxJava 1 (kompatibilitas ekstensi), `WorkManager` `2.9.1`, `Jsoup` `1.18.3`, Coil `2.7.0`, Kotlinx Serialization JSON + Okio + Protobuf `1.9.0`, `ProfileInstaller` `1.4.1`
- **Target SDK:** `minSdk = 26` (Android 8.0) • `compileSdk = 35` • `targetSdk = 35` (Android 15)
- **Pengujian:** JUnit 4, Robolectric `4.14.1` (Native Skia), Compose UI Test, Room & WorkManager Testing (**43 suite / 187 test lulus**, **0 lint error**)

**Signed Production Release:**
Buat file lokal `keystore.properties` (sudah diabaikan `.gitignore`) atau atur variabel lingkungan `MANGAFLOW_KEYSTORE_PATH`, `MANGAFLOW_KEYSTORE_PASSWORD`, `MANGAFLOW_KEY_ALIAS`, dan `MANGAFLOW_KEY_PASSWORD`, lalu jalankan:

```bash
./gradlew assembleRelease --no-daemon
```

</details>

<details>
<summary><strong>Ringkasan Tahapan Pengembangan (Phase 0–15, v1.2.0 – v1.4.2)</strong></summary>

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
| **v1.3.0 (PDF, Webtoon & Kotatsu UX)** | Dukungan lokal `.pdf` (`PdfRenderer <=1440px`), preset 1-tap Webtoon & perbaikan Single Page / tap tengah HUD, transisi Kotatsu, katalog utama source (`SourceCatalogScreen`) + GC cache browse, bootstrap MangaDex + rate limiter + Quick Setup 1-tap | Selesai |
| **v1.4.0 (External Extensions Host)** | Repositori ekstensi eksternal netral, shim kompatibel Mihon/Tachiyomi (`Injekt`, `HttpSource`, `ParsedHttpSource`), trust-gated `ChildFirstPathClassLoader`, installer APK `PackageInstaller`, `ExtensionManager`, dan layar `ExtensionsScreen` (Safe Mode, NSFW toggle, Trust SHA-256) | Selesai |
| **v1.4.1 (R8 Startup Hotfix)** | Perbaikan crash startup R8 Full Mode pada `ExtensionHostInjektBootstrap` (`ClassTypeReference` + aturan ProGuard `TypeReference`) | Selesai |
| **v1.4.2 (TachiyomiX 1.6 & Index v2)** | Dukungan ekstensi `tachiyomix 1.6` (`getMangaUpdate`, `getHomeUrl`, `memo`, manifest `tachiyomix.*`, rentang API `1.3–1.6`), parser format indeks TachiyomiX JSON object & Protobuf (`index.pb`/gzip), serta perbaikan tampilan error & empty-state | Selesai |

</details>
