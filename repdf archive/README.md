# RePDF 1.0.0 — frozen release

This folder is the permanent, finished copy of **RePDF**, the PDF viewer/reader.
Nothing in here is rebuilt or overwritten. The scanner project is a separate,
derived app with its own package id.

## Files

| File | What it is |
|---|---|
| `RePDF-1.0.0.apk` | Signed release APK exactly as shipped and tested on the device |
| `RePDF-1.0.0-source.zip` | Source snapshot at git tag `repdf-1.0.0` (no build dirs, no binary artifacts) |
| `SHA256SUMS.txt` | Checksum of the APK |

## APK facts

| | |
|---|---|
| Package | `com.pdfshelf` |
| Label | RePDF |
| Version | 1.0.0 (versionCode 2) |
| Size | 7.81 MB (8,184,859 bytes) |
| minSdk / targetSdk | 28 / 37 |
| Signature | APK Signature Scheme v3, signed with the **debug keystore** (`49918cea90e05f93…`) |
| Alignment | zipalign 4 |
| SHA-256 | `FEECB6AD1281A80531E6C93EB0F9C1B137145CB4C0FD29225529237EF996108A` |

The debug-key signature was intentional: it lets `adb install -r` upgrade over
the copy already on the test phone without uninstalling, which preserves the
Room library database and thumbnails. It is **not** a Play-ready signing key.

## Install

```
adb install -r "RePDF-1.0.0.apk"
```

## Source

The matching source is in git at tag `repdf-1.0.0`:

```
git checkout repdf-1.0.0
```

## Feature set at 1.0.0

- Library: rounded card, draggable scrollbar, scroll-to-top, tonal action
  buttons, retractable search with a "Search results for …" label, folder
  filter, sort, grid/list.
- Reader: 16 dp rounded page window, floating contents button (top-left),
  Share pill, Drive-style page bubble, nested outline sheet with working
  page jump, Home button.
- Custom PDF outline parser (androidx.pdf ships no outline API).
- All-files storage access — **this is what blocks Play Store publishing**;
  see `PLAY-COMPLIANCE.md` in the scanner project.
