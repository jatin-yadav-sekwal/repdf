<div align="center">

# RePDF

### A simple, fast PDF viewer for Android.

Open a PDF. Read it. Get on with your day. No account, no ads, no uploads.

[![Download APK](https://img.shields.io/badge/Download-APK-2C5C86?style=for-the-badge&logo=android&logoColor=white)](https://github.com/jatin-yadav-sekwal/repdf/releases/latest)
[![Latest release](https://img.shields.io/github/v/release/jatin-yadav-sekwal/repdf?style=flat-square&label=release)](https://github.com/jatin-yadav-sekwal/repdf/releases)
[![Platform](https://img.shields.io/badge/platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white)](#requirements)
[![Min SDK](https://img.shields.io/badge/minSdk-28-blue?style=flat-square)](#requirements)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#tech-stack)

</div>

---

Your phone is full of PDFs: lecture notes, tickets, invoices, manuals, ebooks. RePDF gives them one clean shelf and a reader that opens in a tap.

Most PDF apps bury a simple job under accounts, cloud storage and feature bloat. RePDF is deliberately the opposite — **a small, local-first viewer that is fast to open and easy to live with.**

Built for students, commuters, professionals and anyone on Android who just wants to read a PDF without fighting an app for permission to do it.

## Screenshots

| Library | Reader |
|:---:|:---:|
| <img src="docs/screenshots/library.jpg" width="320" alt="RePDF library showing PDF covers in an adaptive grid with folder filters"> | <img src="docs/screenshots/reader.jpg" width="320" alt="RePDF reader showing a PDF page with back, home and share controls"> |
| **Everything on one shelf.** Covers, folders, search and sorting. | **A reader, not a cockpit.** Full page, tap to hide the controls. |

## Features

**A library that stays out of the way**
- Automatic cover thumbnails in an adaptive grid or compact list
- Search by file name, filter by folder, and sort six ways
- Favourites and multi-select share/delete
- First-run folder setup with add/remove folder controls

**A reader built for reading**
- Continuous scrolling and pinch zoom
- Tap the page to hide the top bar; tap again to bring it back
- Page badge and fast scroller while you scroll
- Contents panel that reads the PDF's own outline and jumps to chapters
- Dedicated full-page mode for posters, banners and large-format plans
- Opens PDFs directly from other apps and shares them back out

**Private by default**
- Only reads folders you explicitly pick with Android's file picker
- No broad storage permission, no `MANAGE_EXTERNAL_STORAGE`
- No internet permission — your documents never leave your phone
- No account, no ads, no analytics, no tracking

**Small details that matter**
- Light and dark themes, with dynamic colour on Android 12+
- Bundled Inter typeface for a consistent look on every phone
- Draggable library scrollbar and back-to-top button
- Rotate the device without losing your place

## Install

### Download the APK (recommended)

1. Open the [latest release](https://github.com/jatin-yadav-sekwal/repdf/releases/latest).
2. Download `app-release.apk` on your phone.
3. Open it and allow installation from your browser or file manager when Android asks.

> RePDF is not on Google Play yet. The APK is a sideload build; updates install over the previous version.

Or install from a computer with ADB:

```bash
adb install -r app-release.apk
```

### Build from source

```bash
git clone https://github.com/jatin-yadav-sekwal/repdf.git
cd repdf
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `.\gradlew.bat` instead of `./gradlew`.

#### Requirements

| Tool | Version |
|---|---|
| JDK | 17 |
| Android Studio | A release that supports AGP 9.5.0 |
| Android SDK | Platform 37 |
| Android device / emulator | Android 8.0 (API 28) or newer |

## Usage

On first launch, pick a folder that contains your PDFs — **Documents**, or a folder inside **Download**. Android does not allow selecting the Download root itself. Add more folders later with **+ Add folder**, or tap **Skip for now** and browse a single PDF from the library.

| Where | Gesture |
|---|---|
| Library | **Tap** a PDF to open it |
| Library | **Long-press** to start multi-select, then favourite, share or delete |
| Library | **Select a folder chip**, then tap its **×** to stop using that folder |
| Reader | **Pinch** to zoom, **scroll** to move through pages |
| Reader | **Tap the page** to show or hide the controls |
| Reader | Tap **Contents** to jump to a chapter or bookmark |

Developer commands:

```bash
./gradlew installDebug        # build and install a debug build
./gradlew testDebugUnitTest   # run the unit tests
./gradlew assembleRelease     # build the optimised release APK
```

## Tech stack

| Layer | Technology |
|---|---|
| Language & UI | Kotlin 2.4.21, Jetpack Compose, Material 3 |
| PDF rendering | `androidx.pdf` 1.0.0-beta01, platform `PdfRenderer` |
| Local index | Room 2.8.5 |
| Preferences | DataStore Preferences 1.3.0 |
| Background work | WorkManager 2.12.0 |
| Build | Gradle 9.8.2, AGP 9.5.0, KSP 2.3.12 |
| Tests | JUnit 4 |

## Architecture

RePDF is a single-module, single-activity app with a small MVVM-style flow. Compose screens observe a `LibraryViewModel`; `PdfRepository` owns scanning, indexing and deletion; Room is the single source of truth; and a manual `Graph` service locator wires the few dependencies together.

```mermaid
flowchart LR
    UI[Jetpack Compose UI] --> VM[LibraryViewModel]
    VM --> Repo[PdfRepository]
    Repo --> Room[(Room index)]
    Repo --> SAF[SAF folder scanner]
    UI --> Viewer[androidx.pdf viewer]
    UI --> Outline[Outline parser]
```

- Folder access uses the Storage Access Framework; no broad storage permission is requested.
- Normal documents render through `androidx.pdf` in a sandboxed service process.
- Covers, page metrics and large-format pages use the platform `PdfRenderer`.
- A custom Kotlin parser reads PDF outlines without a third-party PDF library.
- WorkManager refreshes the index every six hours and backfills covers.

### Project structure

```text
app/src/main/java/com/pdfshelf/
├── data/      Room entity, DAO, repository, DataStore preferences
├── pdf/       Outline model, parser and loader
├── scan/      SAF folder grants and recursive scanner
├── thumbs/    Cover rendering and cache
├── ui/        Compose screens, reader, components and theme
├── util/      Formatting, sharing and thumbnail keys
├── work/      WorkManager sync worker
├── Graph.kt   Manual dependency graph
├── MainActivity.kt
└── PdfShelfApp.kt

docs/          Architecture notes, Play compliance, screenshots
tools/         Helper scripts for test PDFs and brand assets
```

More detail: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Roadmap

- [x] SAF-based library without broad storage permissions
- [x] Grid/list library, search, sorting and folder filters
- [x] Fast `androidx.pdf` reader with page badge and outline navigation
- [x] Favourites, multi-select share and delete
- [x] First-run folder setup and folder removal
- [ ] In-document text search
- [ ] User-created bookmarks and annotations
- [ ] Incremental folder refresh instead of full SAF walks
- [ ] Instrumentation tests and GitHub Actions CI
- [ ] Localisation beyond English
- [ ] Google Play release with an upload key and App Bundle

Have a different idea? [Open an issue](https://github.com/jatin-yadav-sekwal/repdf/issues).

## Contributing

Contributions are welcome — bug reports, fixes, docs and focused features alike.

1. Fork the repository and create a topic branch.
2. Keep the change small and explain the user-visible behaviour.
3. Run the checks:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
4. Open a pull request.

A few ground rules:

- Follow Kotlin official style and the existing Compose patterns.
- Keep storage access scoped to user-granted folders.
- Add tests for parser or repository changes where practical.
- Do not commit keystores, `local.properties`, APKs or build output.

There is no CI pipeline yet, so please make sure the build and tests pass locally before opening a PR.

## License

No `LICENSE` file is present yet. The source is publicly viewable, but it is **not licensed for reuse, modification or redistribution** by default. If you want to use RePDF in your own project, please open an issue to discuss it.

## Support & contact

- **Bug reports and feature requests:** [GitHub Issues](https://github.com/jatin-yadav-sekwal/repdf/issues)
- **Maintainer:** [@jatin-yadav-sekwal](https://github.com/jatin-yadav-sekwal)
- **Security concerns:** please avoid posting sensitive details publicly; open an issue asking for a private channel.

If RePDF makes reading PDFs a little easier, a ⭐ on the repository is appreciated.
