# MangaFlow

![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20API%2026--35-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4)
[![Release](https://img.shields.io/badge/Release-v1.0.0-blue)](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.0.0)
![Tests](https://img.shields.io/badge/Tests-123%20Passed%20%7C%200%20Lint%20Issues-brightgreen)

**MangaFlow** adalah aplikasi pembaca manga dan komik Android yang ringan, mengutamakan mode **offline-first**, dan mendukung berbagai sumber baca. Kamu bisa membaca arsip komik lokal (`.cbz`/`.zip`/folder gambar) sekaligus menelusuri sumber web terbuka dengan **In-App Browser** bawaan untuk login akun secara aman.

---

## Download APK (v1.0.0)

Langsung unduh APK siap instal tanpa perlu compile ulang lewat halaman resmi **[GitHub Releases v1.0.0](https://github.com/Ryn-debugging/fictional-pancake/releases/tag/v1.0.0)**:

- **File APK:** `MangaFlow-v1.0.0-releaseLocal.apk` (**2.4 MB**, optimasi R8 + Baseline Profile, langsung bisa diinstal di Android 8.0+)
- **SHA-256:** `98aaea3134f0522823a4deb7c1c55d6309e5c816a3289b0cf48900318a57df03`

---

## Fitur Utama

- **Baca Komik Lokal & Offline**
  Impor file `.cbz`, `.zip`, atau folder gambar dari penyimpanan perangkat (SAF), lengkap dengan reader mode vertikal, LTR/RTL, halaman ganda (*double-page*), zoom, dimmer layar, dan navigasi tombol volume.
- **Konektor Web Terbuka & Preset HTML**
  Mendukung katalog **MangaDex API**, **OPDS 1.2**, **Custom JSON**, **Authorized JSON**, dan situs web via **HTML Selector** (tersedia preset siap pakai di Source Manager).
- **In-App Browser (`WebView`)**
  Buka situs sumber atau login akun langsung di dalam aplikasi dengan sinkronisasi cookie otomatis ke halaman katalog, gambar sampul, dan unduhan.
- **Unduhan & Update Otomatis di Latar Belakang**
  Antrean download offline dengan jeda/lanjut/ulangi otomatis via `WorkManager`, pantau folder lokal (*Watched Folders*), dan notifikasi chapter baru terjadwal tanpa auto-download.
- **Koleksi, Riwayat & Backup Aman**
  Kelola banyak judul sekaligus (*multi-select*), filter status baca/unduhan, lihat statistik membaca, dan backup/restore koleksi ke JSON tanpa membocorkan kredensial.

---

## Cara Build Sendiri dari Source

Jika ingin membuild sendiri dari repository ini, gunakan varian **`releaseLocal`** agar ukurannya kecil (`~2.4 MB`) dan langsung bisa diinstal.

| Varian APK | Lokasi File | Ukuran | Keterangan |
| --- | --- | --- | --- |
| **Release Local (Disarankan)** | `app/build/outputs/apk/releaseLocal/app-releaseLocal.apk` | **2.4 MB** | Ringan (R8 + Baseline Profile), sudah ditandatangani debug key, siap langsung diinstal |
| **Debug** | `app/build/outputs/apk/debug/app-debug.apk` | **20 MB** | Untuk pengembangan & debugging |
| **Release** | `app/build/outputs/apk/release/app-release-unsigned.apk` | **2.4 MB** | Belum ditandatangani (`app-release.apk` jika `keystore` dikonfigurasi) |

```bash
# 1. Build APK ringan yang langsung bisa diinstal ke HP
./gradlew assembleReleaseLocal --no-daemon

# 2. Pasang ke perangkat/emulator Android lewat ADB
adb install -r app/build/outputs/apk/releaseLocal/app-releaseLocal.apk

# 3. Jalankan seluruh unit test & pengecekan lint
./gradlew testDebugUnitTest --no-daemon
./gradlew lintDebug --no-daemon
```

> **Tips Instalasi:**
> - Jangan instal `app-release-unsigned.apk` secara langsung karena Android akan menolaknya (*"App not installed"*). Gunakan **`app-releaseLocal.apk`**.
> - Jika di HP sudah terpasang versi lama dengan tanda tangan (*signature*) berbeda, **hapus instalasi lama terlebih dahulu** sebelum memasang APK baru.

---

## Keamanan & Kebijakan Sumber

- **Kredensial Terenkripsi:** API key disimpan terenkripsi menggunakan AES-GCM dan otomatis dikecualikan dari file backup serta cadangan sistem Android.
- **Isolasi WebView & Cookie:** `In-App Browser` berjalan secara interaktif dan terlihat, menonaktifkan akses file lokal (`file://`), memblokir skema berbahaya, dan hanya meneruskan cookie sesi HTTPS ke origin yang sama.
- **Tanpa Bypass Anti-Bot:** MangaFlow tidak memalsukan `User-Agent` dan tidak melewati CAPTCHA atau gerbang anti-bot secara otomatis—jika sumber memblokir akses, aplikasi menghentikan permintaan agar pengguna dapat membukanya secara manual melalui browser bawaan.

---

## Detail Teknis & Riwayat Pengembangan

<details>
<summary><strong>🛠️ Tech Stack, Struktur Build & Konfigurasi Signing</strong></summary>

- **Bahasa & UI:** Kotlin `2.0.21` (JVM 17), Jetpack Compose BOM `2024.10.01`, Material 3, Navigation Compose `2.8.4`
- **Database & Penyimpanan:** Room `2.6.1` (Skema v1–v5 dengan migrasi non-destruktif di `app/schemas/`), Android Storage Access Framework (`documentfile:1.0.1`), `CbzRandomAccess`
- **Jaringan & Background:** `WorkManager` `2.9.1`, `Jsoup` `1.18.3`, Coil `2.7.0`, Kotlinx Serialization `1.7.3`, `ProfileInstaller` `1.4.1`
- **Target SDK:** `minSdk = 26` (Android 8.0) • `compileSdk = 35` • `targetSdk = 35` (Android 15)
- **Pengujian:** JUnit 4, Robolectric `4.14.1` (Native Skia), Compose UI Test, Room & WorkManager Testing (**31 suite / 123 test lulus**, **0 lint error/warning**)

**Signed Production Release (Opsional):**
Buat file lokal `keystore.properties` (sudah diabaikan `.gitignore`) atau atur variabel lingkungan `MANGAFLOW_KEYSTORE_PATH`, `MANGAFLOW_KEYSTORE_PASSWORD`, `MANGAFLOW_KEYSTORE_ALIAS`, dan `MANGAFLOW_KEY_PASSWORD`, lalu jalankan:

```bash
./gradlew assembleRelease --no-daemon
```

</details>

<details>
<summary><strong>📋 Ringkasan Tahapan Pengembangan (Phase 0–15)</strong></summary>

| Phase | Fokus Pengembangan | Status |
| --- | --- | --- |
| **Phase 0–2** | Fondasi proyek Gradle, tema Material 3, dan kerangka navigasi UI | Selesai |
| **Phase 3–4** | Database multi-sumber Room & impor arsip lokal `.cbz`/`.zip`/gambar via SAF | Selesai |
| **Phase 5–6** | Mesin pembaca komik (Vertical/Pager/Zoom) & arsitektur konektor sumber modular | Selesai |
| **Phase 7–9** | Pencarian terpadu, Source Manager, antrean download offline, backup JSON, statistik & audit QA | Selesai |
| **Phase 10–11** | Proteksi jaringan (anti-SSRF/redirect downgrade), enkripsi API key AES-GCM & persistensi sumber | Selesai |
| **Phase 12–13** | Unduhan background `WorkManager`, random-access CBZ cepat, mode spread sampul & kontrol tombol volume | Selesai |
| **Phase 14** | Multi-select batch actions Library, filter detail chapter, & pembersihan riwayat baca | Selesai |
| **Phase 15** | Konektor MangaDex/OPDS/JSON/HTML Preset, `In-App Browser` + cookie bridge, Room v5 sinkronisasi otomatis, & APK ringan `releaseLocal` | Selesai |

</details>
