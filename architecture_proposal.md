# MangaFlow — Technical Architecture Proposal

**Application Name:** MangaFlow  
**Proposed Application ID / Namespace:** `com.mangaflow.app`  
**Target Platform:** Android (`minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`)  
**Architecture Style:** Clean Layered MVVM (`Presentation` -> `Domain` <- `Data` + `Core`)

---

## 1. Architectural Goals & Principles

1. **Offline-First & Local Ownership:** All library records, generated cover thumbnails, reading progress, categories, and preferences live locally on-device with zero mandatory accounts or network dependencies.
2. **Strict Separation of Responsibilities:** UI composables are stateless/event-driven; `ViewModel` classes expose immutable `StateFlow<UiState>`; domain models and repository contracts are pure Kotlin; Room, DataStore, and Storage Access Framework (SAF) details stay isolated inside `data/` and `core/`.
3. **Memory-Safe Archive & Image Pipeline:** CBZ archives and image folders are never bulk-loaded into RAM or fully extracted onto disk. Pages are streamed lazily on demand through a custom Coil `Fetcher` with downsampled bitmap decoding.
4. **Legally Obtained Content Policy:** Supports locally imported `.cbz` archives and image folders (`JPG`, `JPEG`, `PNG`, `WEBP`) via Android SAF (`ACTION_OPEN_DOCUMENT` / `ACTION_OPEN_DOCUMENT_TREE` with persistable URI grants). Contains zero unauthorized scraping or DRM circumvention code.

---

## 2. Verified Toolchain & Dependency Matrix

All versions below have been verified (`HTTP 200`) against Google Maven and Maven Central and match the pre-installed JDK 21, Gradle 8.8, and Android SDK 35 environment:

| Category | Artifact / Plugin | Version | Rationale |
| :--- | :--- | :--- | :--- |
| **Build System** | Gradle Wrapper (`./gradlew`) | `8.8` | Matches system Gradle `8.8` |
| **Android Plugin** | `com.android.application` (AGP) | `8.5.2` | Production-stable AGP for Gradle `8.8` & SDK `35` |
| **Language** | `org.jetbrains.kotlin.android` | `2.0.21` | Modern K2 compiler + Compose compiler plugin |
| **Compose Plugin** | `org.jetbrains.kotlin.plugin.compose` | `2.0.21` | Official Kotlin 2.0 Compose compiler integration |
| **Codegen** | `com.google.devtools.ksp` | `2.0.21-1.0.28` | Fast Kotlin Symbol Processing for Room |
| **Serialization** | `org.jetbrains.kotlin.plugin.serialization` | `2.0.21` | Type-safe Navigation routes & JSON Backup/Restore |
| **Compose UI** | `androidx.compose:compose-bom` | `2024.10.01` | Material 3, Foundation, UI, Icons, Tooling |
| **Lifecycle** | `androidx.lifecycle:lifecycle-runtime-compose` | `2.8.7` | `collectAsStateWithLifecycle` & `viewModelFactory` |
| **Navigation** | `androidx.navigation:navigation-compose` | `2.8.4` | Type-safe Kotlinx-Serializable Compose routes |
| **Database** | `androidx.room:room-{runtime,ktx,compiler}` | `2.6.1` | Reactive `Flow` queries, transactions, schema export |
| **Preferences** | `androidx.datastore:datastore-preferences` | `1.1.1` | Async, coroutine-safe theme & reader settings |
| **SAF Helpers** | `androidx.documentfile:documentfile` | `1.0.1` | Traversing SAF `content://` document trees |
| **Image Loading** | `io.coil-kt:coil-compose` | `2.7.0` | Memory/disk LRU cache + custom CBZ stream `Fetcher` |
| **Unit / UI Test** | `junit:junit` + `org.robolectric:robolectric` + `ui-test-junit4` | `4.13.2` / `4.14.1` | Full Activity, Compose UI, SAF, and SQLite tests on JVM |

> [!NOTE]
> **Dependency Injection Choice:** We propose **lightweight constructor-based DI** via an `AppContainer` interface (initialized in `MangaFlowApplication` and wired into AndroidX `CreationExtras` `viewModelFactory`). This satisfies `PRD.md` §6 and `MASTER_PROMPT.md` §3 (*"Avoid unnecessary dependencies"*), eliminates extra annotation-processing overhead on the 2-vCPU VM, and makes injecting test fakes into `ViewModel` and Robolectric tests effortless. (Dagger Hilt remains an optional alternative if you prefer annotation-driven DI.)

---

## 3. Layered Architecture & Data Flow

```mermaid
flowchart TD
    subgraph Presentation["Presentation Layer (Jetpack Compose + MVVM)"]
        UI["Stateless Screens & Material 3 Components"]
        VM["Feature ViewModels (StateFlow UiState)"]
        NAV["MangaFlowNavHost (Type-Safe Routes)"]
        UI -->|"User Events"| VM
        VM -->|"Immutable StateFlow"| UI
        NAV --> UI
    end

    subgraph Domain["Domain Layer (Pure Kotlin)"]
        UC["Focused Use Cases (Import, Dashboard, Progress, Backup)"]
        REPO_IF["Repository Interfaces"]
        MODELS["Domain Models & Enums"]
        UC --> REPO_IF
        REPO_IF --> MODELS
    end

    subgraph Data["Data Layer (Offline-First Persistence & SAF)"]
        REPO_IMPL["Repository Implementations"]
        ROOM["Room Database (Manga, Chapter, Progress, Category)"]
        DS["Jetpack DataStore (Theme & Reader Preferences)"]
        SAF["SAF Importer (CBZ Zip Parser & Folder Scanner)"]
        COIL_CBZ["CbzPageFetcher (Lazy Zip Entry Streamer)"]
        BACKUP["LocalJsonBackupManager (Export / Restore)"]
        REPO_IMPL --> ROOM
        REPO_IMPL --> DS
        REPO_IMPL --> SAF
        REPO_IMPL --> BACKUP
    end

    subgraph Core["Core Layer"]
        THEME["Material 3 Dark-First Design System"]
        DI["AppContainer & DispatcherProvider"]
        UTIL["Natural Sort, Safe URI & Stream Utilities"]
    end

    VM --> UC
    VM --> REPO_IF
    REPO_IMPL -.->|"Implements"| REPO_IF
    Presentation --> THEME
    Data --> UTIL
```

### Package Layout (`app/src/main/java/com/mangaflow/app/`)

```text
com.mangaflow.app/
├── MangaFlowApplication.kt
├── MainActivity.kt
├── core/
│   ├── common/          # AppResult, AppError, DispatcherProvider, NaturalOrderComparator
│   ├── designsystem/    # theme/ (Color, Type, Shape, Theme) & reusable M3 components
│   ├── di/              # AppContainer, DefaultAppContainer, AppViewModelProvider
│   └── util/            # Safe Uri/Stream helpers, file magic-byte & extension validators
├── domain/
│   ├── model/           # Manga, Chapter, ReadingProgress, Category, ReadingStatus, ReaderMode...
│   ├── repository/      # MangaRepository, ChapterRepository, ProgressRepository, PreferencesRepository...
│   └── usecase/         # ImportLocalContentUseCase, ObserveHomeFeedUseCase, RecordPageProgressUseCase...
├── data/
│   ├── local/
│   │   ├── database/    # MangaFlowDatabase, DAOs, Entities, Relations, Room TypeConverters
│   │   └── preferences/ # UserPreferencesDataStore
│   ├── importer/        # SafContentImporter, CbzArchiveInspector (incl. ComicInfo.xml), ThumbnailGenerator
│   ├── image/           # CbzPageKey, CbzPageFetcher (Coil custom Fetcher)
│   ├── backup/          # BackupPayload, LocalJsonBackupManager
│   └── repository/      # Concrete offline-first Repository implementations
└── presentation/
    ├── navigation/      # MangaFlowRoute, MangaFlowNavHost, BottomBarDestination
    ├── home/            # HomeScreen, HomeViewModel, HomeUiState
    ├── library/         # LibraryScreen, LibraryViewModel, LibraryUiState
    ├── search/          # SearchScreen, SearchViewModel, SearchUiState
    ├── detail/          # MangaDetailScreen, MangaDetailViewModel, MangaDetailUiState
    ├── reader/          # ReaderScreen, ReaderViewModel, ReaderUiState, ZoomablePage, ReaderHud
    ├── history/         # HistoryScreen, HistoryViewModel, HistoryUiState
    └── settings/        # SettingsScreen, SettingsViewModel, SettingsUiState
```

---

## 4. Database Schema (`MangaFlowDatabase`)

Aligned with `PRD.md` §7, enriched with `isFavorite`, `sourceType`, `lastModified`, and proper foreign-key cascades & indices so library queries, sorting, favorites, and progress joins execute in `O(log N)`:

```mermaid
erDiagram
    MANGA ||--o{ CHAPTER : "has chapters"
    MANGA ||--o{ READING_PROGRESS : "tracks history"
    CHAPTER ||--o| READING_PROGRESS : "stores chapter position"
    MANGA ||--o{ MANGA_CATEGORY : "categorized in"
    CATEGORY ||--o{ MANGA_CATEGORY : "contains"

    MANGA {
        long id PK
        string title
        string description
        string coverUri
        string author
        string status "READING | COMPLETED | ON_HOLD | PLAN_TO_READ"
        boolean isFavorite
        string ageRating "ALL_AGES | TEEN | MATURE"
        string rootSourceUri "Persistable SAF URI"
        long dateAdded
    }

    CHAPTER {
        long id PK
        long mangaId FK
        string title
        float chapterNumber
        string sourceUri "CBZ file URI or Folder URI"
        string sourceFormat "CBZ | IMAGE_FOLDER | SINGLE_IMAGE"
        int pageCount
        long dateAdded
    }

    READING_PROGRESS {
        long id PK
        long mangaId FK
        long chapterId FK
        int currentPage
        int totalPages
        boolean isCompleted
        long lastReadAt
    }

    CATEGORY {
        long id PK
        string name
        int sortOrder
    }

    MANGA_CATEGORY {
        long mangaId PK,FK
        long categoryId PK,FK
    }
```

---

## 5. SAF Local Import & Memory-Safe Reader Design

### 5.1 Local Import (`Phase 4`)
1. **Permissions:** Requests `Intent.FLAG_GRANT_READ_URI_PERMISSION` via `ActivityResultContracts.OpenMultipleDocuments` (for `.cbz` / standalone images) and `OpenDocumentTree` (for manga/chapter folders), immediately calling `ContentResolver.takePersistableUriPermission` where supported so files remain accessible across reboots.
2. **Validation & Resilience:** Checks both file extension (`.cbz`, `.jpg`, `.jpeg`, `.png`, `.webp`) and binary header signatures (ZIP `PK\x03\x04`, JPEG `FF D8 FF`, PNG `89 50 4E 47`, RIFF/WEBP), skipping system junk (`__MACOSX/`, `.DS_Store`, `Thumbs.db`) and surfacing structured non-crashing error messages on truncated or corrupted archives.
3. **Metadata & Cover Generation:** Parses optional `ComicInfo.xml` inside `.cbz` archives (title, series, writer, summary, number) using Android's pull parser `XmlPullParser`, and generates a compact WebP cover thumbnail (`<= 400px` width using two-pass `BitmapFactory.Options.inJustDecodeBounds` + `inSampleSize`) into `context.filesDir/thumbnails/`.

### 5.2 Reader Engine (`Phase 5`)
1. **Reading Modes:**
   - **Vertical Scroll:** `LazyColumn` with continuous vertical pages, prefetching adjacent items, and viewport-center page tracking (`derivedStateOf` on `LazyListState`).
   - **Horizontal Pager (LTR & RTL):** `HorizontalPager` supporting Left-to-Right (comics) and Right-to-Left (`reverseLayout = true` for traditional manga).
   - **Single & Double Page:** Single-page view by default; landscape/tablet-ready two-page spread pairing (`DoublePageSpread`) that keeps cover/wide-spread aspect ratios intact.
2. **Streaming CBZ Pages via Coil:** Custom `CbzPageFetcher` streams only the visible page's `ZipEntry` from the `ContentResolver` descriptor, letting Coil decode at screen resolution and recycle bitmaps via its bounded memory cache (`25%` app memory cap).
3. **Automatic Progress Saving:** `snapshotFlow { currentPage }` debounced (`300ms`) + immediate flush on `Lifecycle.Event.ON_STOP` / ViewModel `onCleared()` ensures the exact page and chapter survive back-navigation, task-switching, or process death.

---

## 6. Navigation & UI/UX Direction

- **Theme:** Dark-first Material 3 palette (deep obsidian/slate surfaces `#10131A` to reduce eye strain during night reading, crisp accent highlights, clean Light theme counterpart, and `System` default).
- **Primary Bottom Navigation Destinations:**
  1. `Home` (Continue Reading banner, Recently Read, Recently Added, Collection Statistics, Reading History shortcut)
  2. `Library` (Grid/List toggle, Category tabs, Status & Favorites filter chips, Sort sheet, Import FAB)
  3. `Search` (Instant local search across title, author, description, and status filters)
  4. `Settings` (Theme mode, Default Reader preferences, Storage/Thumbnail cache management, JSON Backup & Restore, Content age-rating filter, About)
- **Full-Screen Destinations (Bottom Bar Hidden):**
  - `MangaDetail(mangaId)`
  - `History`
  - `Reader(mangaId, chapterId)` (Immersive fullscreen mode toggling Android `WindowInsetsControllerCompat` system bars on center tap)

---

## 7. Multi-Layer Verification Strategy (Headless VM Compatible)

Because `/dev/kvm` is unavailable in this cloud VM, every phase will be gated by an automated verification pipeline running cleanly via `./gradlew`:
1. **Compilation & Static Analysis:** `./gradlew assembleDebug lintDebug`
2. **Unit Tests:** Domain use cases, natural chapter/page sorting, repository state flows, backup serialization.
3. **Robolectric Integration Tests:** Real Android SQLite Room DAOs & migrations, DataStore preferences, real `.cbz` & malformed-zip stream parsing, thumbnail downsampling, and SAF `ContentProvider` URI handling.
4. **Robolectric + Compose UI Tests:** Launching `MainActivity` and individual screens via `createAndroidComposeRule` / `createComposeRule`, asserting UI tree rendering, bottom navigation transitions, theme switching, search filtering, and reader page navigation.
5. **APK Binary Verification (Phase 9):** `assembleDebug` & `assembleRelease` verified via `aapt2 dump badging` and `apksigner` checks.
