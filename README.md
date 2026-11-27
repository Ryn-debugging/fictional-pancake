# MangaFlow

**MangaFlow** is a native, offline-first Android manga and comic reader built with **Kotlin**, **Jetpack Compose**, and **Material 3**. It is designed for organizing and reading legally obtained personal comic collections (`.cbz` archives and local image folders) with automatic progress tracking and zero mandatory accounts.

---

## Current Milestone Status

- **Phase 0 — Environment Inspection:** Completed
- **Phase 1 — Project Foundation:** Completed
- **Phase 2 — UI Foundation:** Completed (Reusable Material 3 component library, responsive Home/Library/Search/History/Detail/Reader/Settings UI, Loading/Empty/Error states, 19/19 JVM & Robolectric Compose UI tests)
- **Phase 3 — Database:** Planned (awaiting approval)

---

## Tech Stack & Requirements

- **Language:** Kotlin `2.0.21` (JVM target `17`, compiled on JDK `21`)
- **Build System:** Gradle `8.8` + Android Gradle Plugin `8.5.2`
- **Android SDK:** `minSdk = 26` (Android 8.0), `compileSdk = 35`, `targetSdk = 35` (Android 15)
- **UI & Navigation:** Jetpack Compose BOM `2024.10.01`, Material 3, Navigation Compose `2.8.4` (Kotlinx Serialization type-safe routes)
- **Dependency Injection:** Constructor-based DI via `AppContainer` and AndroidX `viewModelFactory`
- **Testing:** JUnit 4, Kotlinx Coroutines Test, Robolectric `4.14.1`, Jetpack Compose UI Test (`ui-test-junit4`)

---

## Setup & Build Commands

Ensure `ANDROID_HOME` (or `local.properties` `sdk.dir`) points to an Android SDK installation containing `platforms;android-35` and `build-tools;35.0.0`, and `JAVA_HOME` points to JDK 17 or JDK 21.

```bash
# Build debug APK
./gradlew assembleDebug

# Run JVM unit + Robolectric Compose UI tests
./gradlew testDebugUnitTest

# Run Android Lint static analysis
./gradlew lintDebug
```

Debug APK output path:
```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## Known Environment Limitations

- In headless Linux environments without `/dev/kvm` hardware virtualization or connected `adb` devices, full Activity lifecycle, Compose UI rendering, and navigation flows are verified via **Robolectric 4.14.1 + Compose UI Test** under `./gradlew testDebugUnitTest`.

---

## Content Source Policy

MangaFlow works strictly with locally imported, legally obtained user content via the Android Storage Access Framework (SAF). It contains no unauthorized scraping, DRM circumvention, or access-control bypass mechanisms.
