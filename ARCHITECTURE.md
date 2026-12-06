# PDF Viewer & Manager — Architecture Decisions

Minimal Material 3 Android app: index every PDF on the device, browse as grid or list
with cover thumbnails, sort, and open a Google-Drive-like reader.

Target: `minSdk 28`, Compose + Material 3, Kotlin UI, Rust for the indexing core.

---

## 1. The one decision that shapes everything: storage access

PDFs are **documents, not media**. That has a hard consequence on modern Android:

| Android | What works for PDFs |
|---|---|
| ≤ 10 (API 29) | `READ_EXTERNAL_STORAGE` + `File` walking. Simple. |
| 11–12 (API 30–32) | `READ_EXTERNAL_STORAGE` still reads all shared files. |
| **13+ (API 33+)** | `READ_MEDIA_*` covers **images/video/audio only** — PDFs are *not* media. MediaStore will only show files **your app owns**. |

So on Android 13+ there are exactly two legal ways to see other apps' PDFs
(Downloads, WhatsApp, Telegram, Drive cache…):

**A. SAF folder grants (Play-safe, recommended default)**
`ACTION_OPEN_DOCUMENT_TREE` → persist the tree URI → walk it. Play Store has no
problem with this, and the user grants exactly `/Download` and
`Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents`.
Downside: SAF `DocumentFile` enumeration is slow (~1–5 ms/file, no bulk stat),
and you cannot watch it with a `ContentObserver` — only re-walk on resume.

**B. All-files access (`MANAGE_EXTERNAL_STORAGE`)**
`Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION` → full `File` + `MediaStore`
visibility, real `ContentObserver`s, instant detection. Downside: Play policy
declaration required and PDF viewers are frequently rejected.

**Decision (shipped): SAF folder grants only.**
The app asks for folders on first run (`ACTION_OPEN_DOCUMENT_TREE`), persists each
grant, and re-walks the granted trees on resume, pull-to-refresh and the 6-hour
worker. All-files access was removed for Play compliance (`PLAY-COMPLIANCE.md`);
the source layer is kept behind one interface so an all-files build remains a
config change, not a rewrite.

Keep the source layer behind one interface so this is a config change, not a rewrite:

```kotlin
interface PdfSource {
    val id: String                              // "media", "tree:<hash>"
    fun scan(full: Boolean, since: Long): List<PdfFile>
    fun absolutePathOf(file: PdfFile): String?  // null under SAF
    fun openFd(file: PdfFile): ParcelFileDescriptor
    fun observeChanges(): Flow<Unit>            // empty flow for SAF sources
}
```

---

## 2. "Rescan everything on launch" → replace with incremental sync

> Note: the shipped SAF-only build cannot use (a) or (b) — SAF exposes neither a
> generation counter nor a `ContentObserver`. It re-walks the granted trees on
> resume, pull-to-refresh and the 6-hour worker. The patterns below still describe
> the MediaStore path and any future source that can report changes.

Full rescan on every cold start is the wrong model: it burns 1–4 s of IO, delays
first paint, and causes visible reordering. Three better patterns, stacked:

**a) MediaStore generation counter — zero-cost "did anything change?"**
`MediaStore.getGeneration(resolver, volume)` is a monotonically increasing
counter bumped by MediaProvider on any insert/update/delete. Persist the last
value in DataStore. On launch:

```
if (generation == lastGeneration) skip scanning entirely  // ~1 ms
```

That alone kills 95% of redundant scans.

**b) ContentObserver → live deltas while the app is alive**
Register on `MediaStore.Files.getContentUri("external")` with
`notifyForDescendants = true`, debounce 400–800 ms (a single Chrome download
fires dozens of callbacks), then query only rows with `DATE_MODIFIED > lastSync`.
New PDFs appear in the grid without any pull-to-refresh.

**c) WorkManager as the safety net**
One periodic job (~6 h, `EXPEDITED` on `ACTION_MEDIA_MOUNTED` / boot) re-runs the
same delta query. Handles the case where the app was killed for hours and the
observer missed events.

**d) Room is the single source of truth**
UI never queries MediaStore. It collects `Flow<List<PdfItem>>` from Room.
Scan → upsert → Flow emits → grid updates. No loading spinner on warm start,
no "empty then pop in" flicker: cached rows paint from disk in <50 ms.

Deletes: a full-sync pass compares `_ID` sets; anything missing gets
`isDeleted = true` (tombstone, not hard delete, so favourites/history survive
a temporarily unmounted SD card).

**What I would *not* do:** a foreground service, or scanning in `Application.onCreate`.
Both make cold start worse, not better.

---

## 3. Thumbnails

Rendering is CPU-bound and each `PdfRenderer` open costs 50–150 ms, so:

- Render **page 0 only**, 480 px wide, JPEG q82, on a white base (PDF pages are
  transparent; without it dark mode bleeds through).
- Cache at `cacheDir/thumbs/<sha1(uri|size|mtime)>.jpg`. **The key is the identity**:
  a document that was edited or replaced in place gets a new name, so a stale cover
  can never masquerade as the current one.
- Two renders at a time (`Semaphore(2)`) on `Dispatchers.IO`. Visible items request
  theirs first; `backfill()` sweeps the rest. Placeholder is a drawn page outline,
  not a spinner.
- `PdfRepository.refresh` re-validates every existing cover against the current key
  (and checks the file still exists). Anything stale is deleted and its `thumbPath`
  reset to null, which re-triggers rendering — this is how the grid self-heals after
  an in-place edit, which the MediaStore generation counter alone would miss.
- Decoding is a plain `BitmapFactory` + a 64-entry `LruCache`; Coil is not needed
  because the files are local and small.
- Close every `Page` immediately — leaking `Page` objects is the #1 `PdfRenderer`
  crash.

---

## 4. Reader ("like Google Drive")

Use **`androidx.pdf:pdf-compose:1.0.0-beta01`** + `pdf-core` + `pdf-document-service`
(stable enough, beta API, Aug 2026) instead of hand-rolling paging:

- It wraps **pdfium** in a sandboxed service process, min supported SDK 28.
- The `PdfViewer` Composable gives you: continuous scroll + fast scroller,
  pinch/double-tap zoom, text selection & copy, in-document search with
  incremental results, password dialog for encrypted PDFs, hyperlinks,
  two-page layout on tablets, form filling, and (optionally) annotation editing.
- Requires `compileSdk 37` and **AGP 9.2.0+**.
- Pass a `content://` URI — it never needs a real file path, so it works
  identically for MediaStore rows and SAF children.

Remaining work is chrome only: tap-to-toggle top bar, page indicator, "open with
other app", share, favourite. Do *not* build a `HorizontalPager` of bitmaps —
it will feel worse than Drive in every way and cost you two weeks.

Fallback for exotic PDFs the beta chokes on: `android.graphics.pdf.PdfRenderer`
(API 21+) in a pager. Keep it behind the same viewer route.

**The 0.5x floor — why `ui/PosterReader.kt` exists.** `PdfView` opens at fit-width
and clamps every path that can change zoom (the `zoom` property consumers, the pinch
handler, the double-tap target) to `MIN_PERMISSIBLE_ZOOM = 0.5f`. A page that has to
be scaled below that to be seen whole — a 5184 pt banner, an A1 poster — therefore
opens cropped, and pinching out snaps back to 0.5x instead of revealing the rest.

Those documents are detected before they ever reach the viewer: page one's size is
read with `PdfRenderer` (`readPageMetrics`) and compared against the window
(`needsPosterReader`). If fit-page would need less than 0.5x, the reader shows
`PosterReader` instead: the page is rendered once at up to 2600 px / 6 MP, displayed
fitted to the screen, pinch zooms 1x–5x, drag pans, double tap toggles fit/2.5x, and
a single tap hides the chrome. Scope is single-page documents; page sets (and
everything that fits at 0.5x) stay on `androidx.pdf` so text selection, search and
reflow keep working.

Two practical notes from building it:

- The viewer's service is `android:isolatedProcess="true"`, so the service process
  also instantiates the `Application` class with no providers. Any startup work
  (WorkManager, DI graph, observers) must be guarded by
  `Application.getProcessName() == packageName`, or the service dies with
  "WorkManager is not initialized properly".
- `SandboxedPdfLoader.openDocument(uri)` is suspend and throws `PdfPasswordException`
  for encrypted files; open it off the main thread and show the password prompt
  rather than a generic error.

---

## 5. Where Rust actually earns its place

Be honest about the boundary: rendering must stay in Kotlin (pdfium is behind
Android's sandboxed service; `androidx.pdf` doesn't expose a C API), and SAF IO
must stay in Kotlin (it's binder calls). Native code wins at **bulk, CPU-bound,
per-file work over bytes you already have**, so scope Rust to:

| Rust task | Crate | Why native |
|---|---|---|
| Metadata + page count for thousands of files | `lopdf` / `pdf` | ~10× faster than opening `PdfRenderer` per file; no 150 ms/instance cost |
| Text extraction → search index | `lopdf` + `tantivy` | Fully in-app full-text search, no cloud, sub-100 ms queries |
| Encrypted PDF detection, tamper check | `lopdf` | Cheap pre-check before the viewer's password dialog |
| Content hash for dedupe / rename detection | `blake3` | SIMD, ~2 GB/s |
| Thumbnail raster sanity check | — | *skip; JVM is fine* |

**Interop: UniFFI, not hand-written JNI.** Define the API once in `.udl` (or with
the proc-macro), generate Kotlin bindings + the C ABI, and call it through
`coroutines` from a `Dispatchers.Default` scope. Build with `cargo-ndk` for
`arm64-v8a` (and `armeabi-v7a` if you care about old devices) — two `.so` files,
~1.5 MB stripped, shipped in `jniLibs`.

```rust
// pdfcore/src/lib.rs
uniffi::setup_scaffolding!();

#[derive(uniffi::Record)]
pub struct PdfMeta {
    pub page_count: u32,
    pub title: Option<String>,
    pub author: Option<String>,
    pub encrypted: bool,
    pub blake3: String,
}

#[uniffi::export]
pub fn inspect(bytes: &[u8]) -> Result<PdfMeta, PdfError> { /* lopdf */ }
```

Rule of thumb: **the MVP needs zero Rust.** Ship the Kotlin indexer first
(`MediaStore` scan + `PdfRenderer` thumbnails), then move `inspect()` to Rust
when you add text search or when profiling shows the indexer dominating startup.
Writing the whole pipeline in Rust while `androidx.pdf` owns rendering just adds
a `cargo-ndk` toolchain to every build for no user-visible gain.

---

## 6. Data model (Room)

```kotlin
@Entity(tableName = "pdfs", indices = [Index(value = ["uri"], unique = true)])
data class PdfEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,              // content://... or file://...
    val sourceId: String,         // "media" | "tree:abc123"
    val displayName: String,
    val folderHint: String,       // "Download", "WhatsApp Documents"
    val sizeBytes: Long,
    val dateModified: Long,       // default sort key
    val dateAdded: Long,
    val pageCount: Int?,          // filled by the Rust/batch pass
    val thumbPath: String?,
    val isFavorite: Boolean = false,
    val isDeleted: Boolean = false,
    val lastOpenedAt: Long? = null,
)
```

Sort in SQL, never in memory:

```kotlin
enum class SortKey { DATE_MODIFIED, NAME, SIZE, DATE_ADDED, PAGES, LAST_OPENED }
// ORDER BY dateModified DESC, name COLLATE NOCASE ASC  (tie-breakers matter)
```

Persist `SortKey` + `ViewMode` in DataStore so the choice survives process death.

---

## 7. UI shell (minimal M3)

- Single `Activity`, `enableEdgeToEdge()`, no navigation graph needed for v1 —
  two routes (`library`, `reader`) via Navigation 3 or a simple sealed state.
- `Scaffold` + `TopAppBar` with a two-line title (`PDFs` / `4 documents · sorted by name`).
- Search expands into an `OutlinedTextField` under the bar instead of a `SearchBar`.
- View toggle: one icon button that flips grid ⇄ list (no segmented control — the
  current mode is obvious from the layout, so a second control adds nothing).
- Sort: `DropdownMenu` anchored to a trailing icon; shows the active key with a check.
- Grid: `LazyVerticalGrid(GridCells.Adaptive(132.dp))`, 2:3 aspect cover, filename
  2 lines, size + date in `labelSmall` `onSurfaceVariant`.
- List: 56 dp row, 40×54 dp thumbnail, name + `12.4 MB · Today · Download`.
- Pull-to-refresh forces a full rescan and repairs anything the generation counter
  cannot see (an in-place edit keeps the same MediaStore row).
- Empty state: "No PDFs found" + button to grant access / scan again.
- No custom theme: `dynamicLightColorScheme` / `dynamicDarkColorScheme` on 12+,
  a neutral fallback palette below. That is what "minimal M3" means — resist
  adding a brand color.
- Register `ACTION_VIEW` + `application/pdf` intent filter so WhatsApp's
  "Open with" lands in your app, and `ACTION_SEND`/`SEND_MULTIPLE` for shares.

---

## 8. Build environment gaps on this machine

- No Android SDK installed (`ANDROID_HOME` unset) — install Android Studio or
  `cmdline-tools` + `platforms;android-37` + `build-tools`.
- No Gradle CLI — use the wrapper (`gradlew`) once a project skeleton exists.
- Rust is installed (good); needs `rustup target add aarch64-linux-android`
  and `cargo install cargo-ndk` + NDK 27+ **only when** you start the Rust crate.
- JDK 22 present; AGP 9.x wants JDK 17+ and Gradle 9.x.

---

## 9. What is built and verified

Scaffold in this repo (`com.pdfshelf`, "PDF Shelf"): Kotlin + Compose + Room, no Rust yet.

| Area | State |
|---|---|
| Storage access | SAF folder grants (`ACTION_OPEN_DOCUMENT_TREE`), first-run folder screen, add/remove folder in the library; no storage permissions |
| Index | `SafScanner` walks the granted trees into Room; tombstones for removals and revoked grants |
| Live updates | Re-walk on resume and pull-to-refresh (SAF has no `ContentObserver`), snackbar "N new PDFs found" |
| Safety net | 6-hour `PeriodicWorkRequest` |
| Covers | `PdfRenderer` cache, content-keyed, self-healing on edits |
| Library | adaptive grid / list, 6 sort keys persisted in DataStore, search, folder chips, multi-select (favourite / share / delete), pull-to-refresh |
| Reader | `androidx.pdf` PdfViewer (page pill, tap-to-hide chrome, share, open-with), `PosterReader` for sub-0.5x pages, password + error states, marks `lastOpenedAt` |
| Typography | Inter (400/500/600/700) bundled in `res/font` and applied to every M3 type role |
| Entry points | `ACTION_VIEW` and `ACTION_SEND` open the reader directly |
| Rotation | `android:screenOrientation="user"` (follows the system toggle) + `configChanges` so rotating never reloads the document |

Emulator pass (Pixel-class, Android 14, 1080×2400): cold start indexing, live add,
in-place replacement (size, page count and cover all refresh), grid/list, sort
(menu opens, order and subtitle update, choice survives process death), search,
favourite, reader scroll across two pages, external `ACTION_VIEW`, light and dark
themes with matching status-bar icon contrast.

Known gaps: Rust `pdfcore` (metadata, hashing, full-text index) is not written yet; the
`androidx.pdf` viewer has no page indicator in the chrome yet (we draw our own pill);
`PosterReader` handles single-page large-format documents only.
