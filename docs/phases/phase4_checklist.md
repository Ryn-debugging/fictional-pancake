# Phase 4 — Local Import Implementation Checklist

**Goal (`PLAN.md` & `PRD.md` §4.3):** Implement Android Storage Access Framework (SAF) local import supporting `.cbz` archives, `.jpg`/`.jpeg`/`.png`/`.webp` images, and local image/series folders with binary validation, `ComicInfo.xml` & filename metadata extraction, memory-safe thumbnail generation, Room persistence, and end-to-end Library -> Manga Detail -> Reader viewing.

---

## 1. Dependencies & Application Image Pipeline
- [x] Add `androidx.documentfile:documentfile:1.0.1` and `io.coil-kt:coil-compose:2.7.0` to `gradle/libs.versions.toml` and `app/build.gradle.kts`.
- [x] Configure `MangaFlowApplication` with a memory-bounded Coil `ImageLoader` registering `CbzPageFetcher` for streaming individual `.cbz` zip entries on demand.

## 2. Core Validation & Natural Sorting (`core/util/`)
- [x] Implement `NaturalOrderComparator` for alphanumeric sorting of chapter and page filenames (`1, 2, 10`).
- [x] Implement `FileFormatValidator` validating supported extensions (`.cbz`, `.jpg`, `.jpeg`, `.png`, `.webp`), filtering OS junk files (`__MACOSX`, `.DS_Store`, `Thumbs.db`), and verifying binary magic-byte headers (`ZIP`, `JPEG`, `PNG`, `RIFF/WEBP`).

## 3. Metadata, CBZ Inspection & Thumbnail Generation (`data/importer/`)
- [x] Implement `ComicInfoMetadataParser` (`ComicInfo.xml` parser + filename series/chapter extractor with safe XML error fallback).
- [x] Implement `CbzArchiveInspector` streaming `.cbz` entries without extracting full archives into RAM, guarding against zip-slip, empty archives, and truncated/corrupted streams.
- [x] Implement `ThumbnailGenerator` using two-pass `BitmapFactory.Options` (`inJustDecodeBounds` + `inSampleSize`) to write compact WebP cover thumbnails under `filesDir/thumbnails/`.

## 4. SAF Import Repository & Reader Page Streamer (`domain/` & `data/`)
- [x] Define `ImportSummary`, `ReaderPageSource`, and `LocalImportRepository` in `domain/`.
- [x] Implement `SafLocalImportRepository` supporting:
  - Persistable SAF read URI permissions (`takePersistableUriPermission` where supported)
  - `.cbz` single and multi-chapter series import
  - Standalone `.jpg`/`.jpeg`/`.png`/`.webp` image import
  - Local folder import (`OpenDocumentTree` & `file://` directories) for both flat image folders and multi-chapter series folders
- [x] Implement `LocalChapterPageLoader` & `CbzPageFetcher` so imported local chapters render real page images inside `ReaderScreen`.
- [x] Wire `LocalImportRepository` and `LocalChapterPageLoader` into `AppContainer` and `AppViewModelProvider`.

## 5. UI Integration (`LibraryScreen`, `HomeScreen`, `MangaCoverArt`, `ReaderScreen`)
- [x] Enhance `MangaCoverArt` (and cards/detail/history screens) to display generated local cover thumbnails via `coverUri`.
- [x] Add SAF Import Dialog & FAB to `LibraryScreen` (reachable from `HomeScreen`) wired to `OpenMultipleDocuments` and `OpenDocumentTree` launchers, with progress state and result/error feedback.
- [x] Connect `ReaderViewModel` and `ReaderScreen` to load and render actual imported pages from `.cbz`, image folders, and standalone images.

## 6. Unit & Integration Verification (`app/src/test/`)
- [x] Unit tests for `NaturalOrderComparator`, `FileFormatValidator` (valid headers, disguised files, zero-byte files), and `ComicInfoMetadataParser` (valid & malformed XML).
- [x] Integration tests (`LocalImportIntegrationTest`) testing:
  - Valid `.cbz` archive import with `ComicInfo.xml` + real PNG pages -> cover thumbnail generated -> persisted in Room (`Manga`, `Chapter`, `Category`) -> pages resolved for Reader
  - Multi-chapter series folder & flat image folder (`.jpg`, `.png`, `.webp`) import
  - Standalone image import
  - Corrupted/truncated `.cbz`, empty `.cbz`, unsupported `.pdf`/`.txt` files, and unreadable URIs handled safely without crashing or polluting Room
- [x] End-to-end UI & ViewModel integration test (`Phase4EndToEndUiTest`) verifying imported local manga appears in `LibraryScreen`, opens in `MangaDetailScreen`, and renders pages in `ReaderScreen` while saving reading progress.
- [x] Run `./gradlew assembleDebug`, `./gradlew testDebugUnitTest`, and `./gradlew lintDebug` (`36/36` tests passed, `0` lint issues).

## 7. Documentation & Local Git Commit
- [x] Update `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, `DEVELOPMENT_LOG.md`, and mark `phase4_checklist.md` completed.
- [x] Create local commit `feat: implement local manga import` without pushing remotely.
