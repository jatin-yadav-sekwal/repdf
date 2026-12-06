# RePDF

RePDF is an Android PDF library and reader built with Kotlin and Jetpack Compose.
It indexes PDFs from folders the user explicitly grants through the Storage Access
Framework (SAF), keeps that index in Room, and opens documents in
[`androidx.pdf`](https://developer.android.com/jetpack/androidx/releases/pdf) while
providing its own library, chrome, thumbnails and table-of-contents navigation.

The application ID is `com.pdfshelf`; the Gradle root project is `PdfShelf`; the
user-facing name is **RePDF**.

## Why it exists

Android does not let a document app read arbitrary PDFs without broad storage
access, and `MANAGE_EXTERNAL_STORAGE` is not a qualifying use case under Google
Play policy. RePDF solves this with scoped folder grants: the user picks document
folders once, the app persists read access to them, and nothing outside those
folders is visible. The result is a local-only library with no network permission,
no account, and no document uploads.

Key characteristics:

- Single-module, single-activity Compose application.
- Local Room index; the UI only observes the database.
- SAF-based folder discovery with persisted, revocable permissions.
- `androidx.pdf` rendering in a sandboxed service process.
- Platform `PdfRenderer` for covers, page metrics and large-format pages.
- No dependency-injection framework, no navigation framework, no network stack.

## Screenshots

The repository contains a preview of the adaptive launcher icon, but no in-app
screenshots are currently checked in.

![RePDF adaptive launcher icon preview](docs/icon-preview.png)

> **Screenshot placeholders.** Real device captures still need to be added. When
> available, place them under `docs/screenshots/` and replace the rows below.
> Do not commit mocked or generated UI images as if they were real captures.

| Screen | Planned asset (not present) |
|---|---|
| Library, grid view | `docs/screenshots/library-grid.png` |
| Library, list view with folder chips | `docs/screenshots/library-list.png` |
| Reader with page badge and chrome | `docs/screenshots/reader.png` |
| Contents (PDF outline) sheet | `docs/screenshots/contents.png` |
| First-run folder setup | `docs/screenshots/setup.png` |

## Features

Only behavior present in the source is listed. Items that are commonly assumed
but not implemented are called out explicitly.

### PDF document management

- First-run setup screen that asks for document folders, supports adding several,
  removing a grant, continuing, or skipping setup.
- Persisted SAF tree grants via `ACTION_OPEN_DOCUMENT_TREE`; the picker starts in
  `Documents` because Android 11+ blocks granting the `Download` root itself.
- Recursive folder walk (maximum depth 8) accepting PDFs by MIME type
  `application/pdf` or a `.pdf` extension.
- Add and remove folders from the library; removing a folder revokes the grant and
  tombstones its indexed rows without deleting the files.
- Covers, filenames, size and modified date rendered in an adaptive grid or list.
- Six sort orders: date modified, name, size, date added, page count and recently
  opened. The choice is persisted in DataStore.
- Favourite flag per document, toggled from the multi-select bar.
- Multi-select by long-press, then favourite, share or delete in bulk.
- Navigation guard: pages are marked opened when the reader is entered.
- Tombstoning instead of hard deletion for rows that disappear, so favourites and
  open history survive a temporarily unavailable folder or SD card.

### Document rendering and viewing

- Normal PDFs open through `androidx.pdf`'s `SandboxedPdfLoader` and `PdfViewer`
  with continuous scrolling and pinch zoom.
- Single-page documents whose page cannot fit within the viewer's minimum 0.5×
  zoom (banners, posters, plans) use a custom `PosterReader` instead.
- PDF pages are displayed in an inset, rounded page window; the top chrome fades
  and slides away on tap without re-laying out the document.
- Page badge and fast scroller come from `androidx.pdf`; their dimensions,
  drawables and colors are overridden in app resources.
- Rotation is handled with `android:screenOrientation="user"` plus `configChanges`,
  so changing orientation does not reload the document.
- Explicit reader states: opening, password-protected, permission lost, generic
  failure.

### Page navigation

- Continuous vertical scrolling with the library's fast scroller and page badge.
- Back button and Home action return to the library.
- Contents button opens the document outline when one exists.
- Tapping an outline entry scrolls to its page; the current section's branch is
  expanded automatically and the active page is highlighted.
- Broken or unresolved outline destinations are shown but disabled.
- Back-to-top floating button and draggable scrollbar in the library.

### Zoom and reading controls

- Pinch zoom and scrolling in `PdfViewer`.
- `PosterReader` supports pinch zoom from 1× to 5×, panning bounded to the image,
  double-tap to jump between fit and 2.5×, and single-tap chrome toggling.
- Tap-to-hide chrome is implemented without consuming pointer events, so the
  viewer keeps its own interactions.

### Search and bookmarks

- Library search filters by filename with SQL `LIKE` and escaping; results update
  as the query changes.
- Folder chips filter the shelf to one granted folder.
- The "Contents" sheet reads the PDF's own outline (bookmarks/table of contents)
  using a custom parser that supports classic xref tables, xref streams, object
  streams, broken-xref fallback scanning and non-ASCII titles.
- Favourites are supported.

Not implemented: full-text search inside PDFs, user-created bookmarks, and
annotations.

### File handling

- Open a single PDF outside the library with `ACTION_OPEN_DOCUMENT`; the grant is
  persisted and the document is registered in the library.
- `ACTION_VIEW` and `ACTION_SEND` intent filters open a PDF handed over by another
  app directly in the reader.
- Share one or many selected PDFs through `ACTION_SEND` /
  `ACTION_SEND_MULTIPLE` with a read-permission flag.
- Delete with confirmation; the app asks the content provider to delete the
  document and falls back to deleting a local path when one is known.
- Snackbar feedback for new documents, delete results and failures.

### User experience and accessibility

- Material 3 with dynamic color on Android 12+, and explicit light/dark fallback
  palettes below that.
- Inter (bundled; SIL Open Font License) applied to every Material 3 type role, so
  OEM system fonts do not change the UI.
- Edge-to-edge layout with status/navigation bar insets respected.
- Adaptive grid (`GridCells.Adaptive(132.dp)`) and compact list layout.
- Empty states for no folder, no PDFs, no search matches and a missing folder.
- Content descriptions on icon-only controls and labelled destructive actions.
- English-only resource set (`localeFilters += "en"`).

### Performance optimizations

- SQL-side filtering and ordering; the UI never sorts a full in-memory list.
- Warm start paints from Room rather than waiting for a folder scan.
- 20-second refresh cooldown for non-forced scans.
- Thumbnail cache keyed by `SHA-1(uri|size|modified)`, so edited files
  self-invalidate; at most two renders at a time; 600-file cap; in-memory decode
  cache of 64 covers.
- Outline parsing capped at 96 MB and cached in a six-entry `LruCache`.
- Poster rendering bounded to a 2600 px edge and 6 megapixels.
- All scanning, rendering and file work runs on `Dispatchers.IO`.
- WorkManager backfills at most 48 missing covers per sync.

## Technology stack

| Technology | Version | Responsibility |
|---|---|---|
| Kotlin | 2.4.21 | Application language and Compose compiler plugin |
| Android Gradle Plugin | 9.5.0 | Android build, R8, resource shrinking |
| Gradle | 9.8.2 | Build system (wrapper) |
| KSP | 2.3.12 | Room annotation processing |
| Jetpack Compose BOM | 2026.09.00 | Compose UI and Material 3 |
| Compose Material 3 | BOM-managed | UI components and theming |
| `androidx.pdf` | 1.0.0-beta01 | PDF viewer, sandboxed document loader, service process |
| Android `PdfRenderer` | Platform (API 28+) | Cover thumbnails, page metrics, poster rendering |
| Room | 2.8.5 | Local PDF index and queries |
| DataStore Preferences | 1.3.0 | Sort/view/setup/sync preferences |
| WorkManager | 2.12.0 | Periodic background refresh and cover backfill |
| Lifecycle / ViewModel Compose | 2.11.0 | State collection and ViewModel integration |
| Activity Compose | 1.13.0 | Single-activity Compose host |
| Core KTX | 1.19.1 | AndroidX core utilities |
| JUnit | 4.13.2 | Unit tests |

The application also contains a hand-written PDF outline parser in Kotlin. It uses
`java.util.zip.Inflater` only; there is no third-party PDF parsing library.

## Architecture

RePDF follows a pragmatic MVVM-style, unidirectional flow:

- **Presentation:** Compose screens in `com.pdfshelf.ui`, a single
  `ComponentActivity`, and `LibraryViewModel` exposing `StateFlow`.
- **Business logic:** `PdfRepository` coordinates scanning, upserting, tombstoning,
  deletion and external-document registration. `OutlineRepository`,
  `PdfOutlineReader`, `ThumbnailStore` and `DocumentAccess` provide the supporting
  operations.
- **Data:** Room is the single source of truth for the library; DataStore holds
  preferences and the setup flag.
- **Dependency injection:** a manual service locator, `Graph`, initialized once in
  `PdfShelfApp` for the main process only.
- **Navigation:** no Navigation library. `PdfShelfRoot` switches between setup,
  library and reader using saved Compose state, plus back handlers.
- **State management:** Room and DataStore flows are converted to `StateFlow` in
  the ViewModel and collected with `collectAsStateWithLifecycle`; only transient UI
  state uses `remember` / `rememberSaveable`.

```mermaid
flowchart TD
    A[MainActivity<br/>ACTION_VIEW / ACTION_SEND] --> B[PdfShelfRoot]
    B --> C[LibrarySetupScreen]
    B --> D[LibraryScreen]
    B --> E[ReaderScreen / PosterReader]

    D --> F[LibraryViewModel]
    C --> F
    F --> G[PdfRepository]
    F --> H[LibraryPrefs<br/>DataStore]
    F --> T[ThumbnailStore]

    G --> S[SafScanner]
    S --> DA[DocumentAccess<br/>SAF tree grants]
    G --> R[PdfDao<br/>Room / SQLite]
    G --> T

    E --> L[SandboxedPdfLoader<br/>androidx.pdf service]
    E --> O[OutlineRepository]
    O --> P[PdfOutlineReader]
    E --> PM[PdfRenderer<br/>metrics / poster]

    W[PdfSyncWorker<br/>WorkManager, every 6 h] --> G
```

### PDF rendering pipeline

1. **Discovery.** `SafScanner` walks each persisted tree URI with
   `DocumentsContract` queries, builds document URIs, and returns `ScannedPdf`
   records. Files are matched by PDF MIME type or `.pdf` extension. The walk is
   capped at depth 8 and wrapped in `runCatching` per cursor.
2. **Indexing.** `PdfRepository.refresh` runs under a mutex, scans, then in one Room
   transaction upserts rows and tombstones `SOURCE_TREE` rows that disappeared. A
   non-forced refresh exits early when the index is non-empty and the last sync is
   under 20 seconds old. With no folder grants, all tree rows and legacy `media`
   rows are tombstoned.
3. **Display.** The library observes a `RawQuery` flow. Visible covers request a
   thumbnail; `ThumbnailStore` renders page 1 with `PdfRenderer`, writes a 480 px
   wide JPEG (quality 82, white background), records the page count, and prunes the
   cache down to 600 files. Decoded covers are cached in a 64-entry `LruCache`.
4. **Reading.** `ReaderScreen` first reads page geometry with `PdfRenderer`. If the
   document is a single page that would require less than 0.5× zoom to fit, it uses
   `PosterReader`; otherwise it opens the document with `SandboxedPdfLoader` and
   hands it to `PdfViewer`. The loader runs in the isolated
   `:androidx.pdf.service.PdfDocumentServiceImpl` process.
5. **Contents.** `OutlineRepository` reads the file into memory (up to 96 MB),
   parses the outline with `PdfOutlineReader`, and caches the result. Encrypted
   documents yield no outline.

### State and error handling

- Library search, sort, view mode, folder filter, access-granted, syncing and
  notices are `StateFlow`s.
- The reader keeps document, error, outline, page metrics and chrome visibility in
  Compose state; `openUri`/`openTitle` are saveable across process death.
- File and provider operations use `runCatching`; failures degrade to an empty
  outline, a placeholder cover, or a reader error message rather than a crash.
- `PdfPasswordException` and `SecurityException` get specific messages; other open
  failures use the exception message or a generic fallback.
- Deletion reports how many documents were removed and how many failed.

## Project structure

```text
.
├── app/
│   ├── build.gradle.kts              # App config, SDK levels, signing, R8
│   ├── proguard-rules.pro            # Keep rules for androidx.pdf, Room, WorkManager
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # Activity, intents, no permissions
│       │   ├── java/com/pdfshelf/
│       │   │   ├── MainActivity.kt           # Compose host, external intents
│       │   │   ├── PdfShelfApp.kt            # Application, Graph init, worker scheduling
│       │   │   ├── Graph.kt                  # Manual dependency graph
│       │   │   ├── data/                     # Room entity/DAO/database, repository, preferences
│       │   │   ├── pdf/                      # Outline model, loader, custom PDF outline parser
│       │   │   ├── scan/                     # SAF folder grants, recursive scanner
│       │   │   ├── thumbs/                   # Thumbnail rendering and cache
│       │   │   ├── ui/                       # Compose screens, reader, theme, components
│       │   │   ├── util/                     # Formatting, intents, thumbnail key
│       │   │   └── work/                     # WorkManager worker and scheduler
│       │   └── res/                          # Compose/M3 resources, Inter fonts, icons
│       └── test/
│           ├── java/com/pdfshelf/pdf/        # JUnit tests for the outline parser
│           └── resources/pdf/                # PDF fixtures for those tests
├── docs/                             # Architecture, Play compliance, icon preview
├── gradle/
│   ├── libs.versions.toml            # Version catalog
│   └── wrapper/                      # Gradle wrapper
├── logos/                            # SVG/PNG brand assets and preview page
├── tools/                            # Python helpers for demo/test PDFs and logos
├── repdf archive/                    # Frozen 1.0.0 APK/source snapshot (not built)
├── build.gradle.kts                  # Root plugins
├── settings.gradle.kts               # Repositories and :app module
├── gradle.properties                 # Gradle/Kotlin flags
└── README.md
```

`dist/` and APK/ZIP files under `repdf archive/` are gitignored local artifacts.
`local.properties` is generated locally and is not committed.

## Requirements

Derived from the Gradle configuration:

| Requirement | Value |
|---|---|
| JDK | 17 (source/target compatibility and Kotlin `jvmTarget`) |
| Kotlin | 2.4.21 |
| Android Gradle Plugin | 9.5.0 |
| Gradle | 9.8.2 (wrapper) |
| KSP | 2.3.12 |
| Compile SDK | 37 |
| Target SDK | 37 |
| Minimum SDK | 28 (Android 8.0) |
| Android Studio | A release that supports AGP 9.5.0; command-line builds work with JDK 17+ |
| Device/emulator | Android 8.0 (API 28) or newer |

The build requires the Android SDK Platform 37 and matching build tools to be
installed. `compileSdk = 37` also requires a current Android Studio/AGP toolchain.

## Getting started

### Clone

```bash
git clone https://github.com/jatin-yadav-sekwal/repdf.git
cd repdf
```

### Open

Open the repository root in Android Studio and let it sync. On first import,
Android Studio creates `local.properties` with your SDK path. For command-line
builds, create it manually if needed:

```properties
sdk.dir=/absolute/path/to/Android/Sdk
```

Do not commit `local.properties`.

### Build

Windows (PowerShell):

```powershell
.\gradlew.bat assembleDebug
```

macOS/Linux:

```bash
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Compose
tooling is included in debug builds, so the debug APK is substantially larger than
release.

### Run

From Android Studio, select the `app` configuration and a device. From the command
line with a connected device or running emulator:

```bash
./gradlew installDebug
```

Or install an existing APK directly:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On first launch, pick at least one folder containing PDFs, or skip setup and use
**+ Add folder** later.

## Configuration

| File | Purpose |
|---|---|
| `local.properties` | Local Android SDK path (`sdk.dir`); gitignored |
| `app/build.gradle.kts` | Application ID, SDK levels, version, signing, R8, resource settings |
| `gradle/libs.versions.toml` | Central dependency and plugin versions |
| `gradle.properties` | 4 GB Gradle JVM, parallel builds, build cache, configuration cache disabled, AndroidX/non-transitive R class, official Kotlin style |
| `app/proguard-rules.pro` | Keep rules required by `androidx.pdf`, Room, WorkManager, DataStore, Compose |
| `app/src/main/res/xml/backup_rules.xml` | Excludes caches from full backup |
| `app/src/main/res/xml/data_extraction_rules.xml` | Cloud backup excludes caches; device transfer includes database and shared preferences |

There are no environment variables, API keys, or remote service endpoints. The app
declares no internet permission and has no network dependency.

### Release signing

The current `release` build type is intentionally configured to sign with the
standard local Android debug keystore so that sideloaded updates install over
previous builds without an uninstall that would wipe the library database. This is
a sideload convenience, not a Play Store signing setup.

For a Play upload, replace the release signing configuration with a dedicated
upload keystore, keep the keystore and its properties out of version control, and
enrol in Play App Signing. Never commit keystores or signing passwords. The
`.gitignore` already excludes `*.jks`, `*.keystore`, `keystore.properties` and
`local.properties`.

## PDF rendering and performance

### Implemented behavior

- **Rendering engine.** `androidx.pdf` 1.0.0-beta01 renders normal documents via a
  sandboxed pdfium service. The app closes each `PdfDocument` in a
  `DisposableEffect` when the reader leaves composition.
- **Page strategy.** Continuous scrolling; no page is pre-rendered by app code for
  the normal viewer. Page geometry is read once with `PdfRenderer` to decide
  between the stock viewer and `PosterReader`.
- **Large documents.** Outlines are skipped above 96 MB to avoid loading an
  unbounded file into memory. Documents larger than that still render normally;
  only the Contents button is unavailable. The outline cache holds six documents.
- **Large-format pages.** Single-page documents needing less than 0.5× zoom use a
  bitmap rendered at up to 2600 px on the longest edge and 6 megapixels, with
  1×–5× zoom. This avoids the stock viewer's minimum-zoom crop.
- **Covers.** Page 1 only, 480 px wide, JPEG quality 82, rendered on a white base.
  Renders are limited to two concurrent jobs with `Semaphore(2)`; the cache is
  pruned to 600 files; decoded covers use a 64-entry `LruCache`.
- **Cache identity.** The cache filename is `SHA-1(uri|size|modified)`. An in-place
  edit changes the key, so the old cover is deleted and regenerated instead of
  masquerading as the current file.
- **Database work.** Filtering, search and sorting happen in SQLite. The Room flow
  emits only the current query result.
- **Background work.** Scanning, thumbnail rendering, outline loading and metadata
  reads use `Dispatchers.IO`. WorkManager runs a periodic refresh every six hours
  with a battery-not-low constraint and backfills up to 48 covers.
- **Memory hygiene.** `PdfRenderer.Page` objects are closed immediately, rendered
  bitmaps are recycled after JPEG encoding, and the reader holds only the currently
  open document.
- **Refresh strategy.** A forced refresh walks every granted tree. A resume, app
  start or worker refresh respects a 20-second cooldown and exits early when the
  cooldown has not elapsed. Missing rows are tombstoned in one transaction.

### Not implemented (potential future work)

- Incremental SAF change detection. SAF does not expose a MediaStore generation
  counter or a `ContentObserver`; the current implementation re-walks trees.
- A complete page-count pass. `pageCount` is filled when the cover is rendered, so
  page-count sorting is partial until covers have been generated.
- Cover prefetching ahead of the visible grid, or rendering multiple cover sizes.
- In-document full-text search, text-selection UI, or form support beyond whatever
  `PdfViewer` provides.

## Permissions and security

- **Manifest permissions: none.** There is no `READ_EXTERNAL_STORAGE`,
  `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `INTERNET` or camera permission.
- **Document access.** The app relies on SAF. Folder access is persisted with
  `takePersistableUriPermission(..., FLAG_GRANT_READ_URI_PERMISSION)` for tree
  URIs; single documents use `ACTION_OPEN_DOCUMENT` and the app attempts to
  persist read access for them as well. Removing a folder calls
  `releasePersistableUriPermission`.
- **URI handling.** Document URIs are stored in Room as strings. The app opens
  descriptors or streams through `ContentResolver`; it does not assume filesystem
  paths. A `path` column exists for legacy/local deletion but is `null` for SAF
  documents.
- **Privacy.** There is no network permission or networking library, so documents
  and metadata cannot leave the device through the app. Only granted folders are
  queried.
- **Temporary data.** Thumbnails live in `cacheDir/thumbs` (JPEG covers, no PDF
  copies). The cache is excluded from Android backup and is pruned by file count.
  Outline bytes and poster bitmaps are held in memory only for the active session.
- **Backup.** `android:allowBackup="true"`. Caches are excluded; the Room index and
  preferences may be included in cloud backup, and device transfer includes the
  database and shared preferences. The index contains URIs and metadata, not PDF
  contents.
- **Signing.** Release builds currently use the public debug signing key for
  sideload continuity. This is not suitable for Play distribution; see
  [Release signing](#release-signing).

## Testing

The repository contains **unit tests only**; there is no `androidTest` source set
and no instrumentation test runner configured.

`app/src/test/java/com/pdfshelf/pdf/PdfOutlineReaderTest.kt` contains seven JUnit 4
tests over PDF fixtures in `app/src/test/resources/pdf/`:

- flat outline through a classic xref table;
- nested outline structure and page targets;
- documents without an outline;
- outline stored in an object stream behind an xref stream;
- empty/garbage input returning an empty result;
- corrupted xref offsets recovered by the scan fallback;
- non-ASCII outline titles.

Run the unit tests:

```bash
./gradlew testDebugUnitTest
```

Run all variants' unit tests:

```bash
./gradlew test
```

Run only the outline tests:

```bash
./gradlew testDebugUnitTest --tests "com.pdfshelf.pdf.PdfOutlineReaderTest"
```

Report: `app/build/reports/tests/testDebugUnitTest/index.html`.

No CI workflow is configured in the repository; builds and tests are run locally.

## Build and release

### Debug

```bash
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.

### Release APK

```bash
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`.

Release builds enable R8 minification and resource shrinking. Keep rules are in
`app/proguard-rules.pro`. The release configuration also disables dependency
metadata and limits resources to English.

### App Bundle

```bash
./gradlew bundleRelease
```

Output: `app/build/outputs/bundle/release/app-release.aab`.

An AAB is generated by the configured task, but the current signing setup uses the
debug key. Configure a proper upload key before publishing.

### Versioning

`versionCode` and `versionName` are declared in `app/build.gradle.kts`
(currently `2` / `1.0.0`). Increment `versionCode` for every distributed build.

## Roadmap

These are possible improvements, not implemented functionality:

- Incremental folder refresh or a change-aware content source to replace full SAF
  walks.
- In-document text search and user-created bookmarks/annotations.
- A background page-count pass so PAGES sorting is complete.
- Thumbnail prefetching and multi-density cover sizes.
- Instrumentation/UI tests and a GitHub Actions workflow for build, unit tests and
  lint.
- Localization beyond the current English-only resource set.
- A Play-ready signing and bundle pipeline with an upload key.
- Tablet/foldable two-pane library and reader layout.

## Contributing

1. Fork the repository and create a topic branch.
2. Build and test locally before opening a pull request:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
3. Follow the existing conventions:
   - Kotlin official code style (`kotlin.code.style=official`), 4-space indentation.
   - Compose-first UI; keep screens and components in `com.pdfshelf.ui`.
   - Keep business logic in `PdfRepository` or the focused helper objects, not in
     composables.
   - Prefer `StateFlow`/Room flows over ad-hoc mutable state for persisted data.
   - Do not add broad storage permissions; the SAF model is intentional.
   - Add unit tests for parser or repository behavior where practical.
4. Keep commits focused and describe user-visible behavior in the pull request.
5. Do not commit keystores, signing properties, `local.properties`, APKs or build
   output.

There is no CI pipeline or formal review policy in the repository yet; a pull
request should at minimum build and pass the existing unit tests.

## License

No `LICENSE` file is present in this repository. The source is publicly available,
but no license is granted for reuse, modification or redistribution by default.
Add an explicit license before treating the project as open source for
contributions.

## Documentation

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — design decisions and background.
- [`docs/PLAY-COMPLIANCE.md`](docs/PLAY-COMPLIANCE.md) — Play policy status and
  remaining submission tasks.
- [`repdf archive/README.md`](repdf%20archive/README.md) — frozen 1.0.0 build notes.
