# Phase 9 — Final Testing & Release APK Checklist

**Goal:** Perform a complete 16-point application audit across Phases 1–8, harden release configuration (`versionCode = 100`, `versionName = "1.0.0"`, R8 `proguard-rules.pro`, cloud backup cache exclusions, synchronous preference StateFlow updates), add final scale/restart/viewport QA tests, verify clean builds (`clean`, `assembleDebug`, `assembleRelease`, `testDebugUnitTest`, `lintDebug`), prepare final release documentation (`FINAL_TEST_REPORT.md`, `RELEASE_NOTES.md`), and commit `release: complete MangaFlow development` locally.

---

## 1. Complete 16-Point Application Audit & Release Hardening
- [x] Audited layered MVVM + Repository + constructor DI architecture (`presentation`, `domain`, `data`, `core`).
- [x] Audited `MangaFlowDatabase` v2 schema export and explicit `DatabaseMigrations.MIGRATION_1_2` (no destructive fallbacks).
- [x] Audited ViewModels and repositories; refined `PersistentUserPreferencesRepository` to update `StateFlow` synchronously prior to mutex-serialized disk persistence.
- [x] Updated `backup_rules.xml` and `data_extraction_rules.xml` to exclude `downloads/` alongside `thumbnails/` from Android Auto Cloud Backup.
- [x] Updated `app/build.gradle.kts` to `versionCode = 100`, `versionName = "1.0.0"`, with optional `MANGAFLOW_KEYSTORE_*` release signing support.
- [x] Hardened `app/proguard-rules.pro` for Room entities/projections/enums, Kotlinx Serialization routes/DTOs/backups, and Coil custom components.

## 2. Final QA Test Suite & Verification
- [x] Created `Phase9FinalQaAuditTest.kt` (`Phase9FinalQaAuditUnitTest` 2/2 + `Phase9ResponsiveViewportUiTest` 2/2) covering 120-manga / 360-chapter scale, backup round-trip, cold restart survival, `BuildConfig` metadata, and `360x640` / `840x600` viewports.
- [x] Executed `./gradlew clean` (`BUILD SUCCESSFUL`).
- [x] Executed `./gradlew assembleDebug` (`BUILD SUCCESSFUL` — `19,091,766` bytes).
- [x] Executed `./gradlew testDebugUnitTest` (`BUILD SUCCESSFUL` — **66 / 66** tests passed, `0` failures).
- [x] Executed `./gradlew lintDebug` (`BUILD SUCCESSFUL` — `No issues found.`, `0` errors, `0` warnings).
- [x] Executed `./gradlew assembleRelease` (`BUILD SUCCESSFUL` — `2,036,445` bytes R8-minified APK).
- [x] Verified both APKs via `aapt2 dump badging` (`com.mangaflow.app`, `versionName='1.0.0'`, `versionCode='100'`, `minSdkVersion='26'`, `targetSdkVersion='35'`).

## 3. Final Documentation & Local Release Commit
- [x] Prepared `FINAL_TEST_REPORT.md` and `RELEASE_NOTES.md`.
- [x] Updated `README.md`, `ARCHITECTURE.md`, `CHANGELOG.md`, and `DEVELOPMENT_LOG.md`.
- [x] Created final local Git commit `release: complete MangaFlow development` without pushing remotely.
