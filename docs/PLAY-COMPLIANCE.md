# Play Store compliance — status

Checked against Google Play policy as of November 2026. This file tracks the
submission blockers for **RePDF Scanner** (derived from RePDF 1.0.0).

## Blockers that were present in RePDF 1.0.0 — now fixed

| # | Issue | Fix |
|---|---|---|
| 1 | `MANAGE_EXTERNAL_STORAGE` (All files access). A document viewer/scanner is **not** a qualifying category; requesting it gets the app rejected | Removed from the manifest |
| 2 | `READ_EXTERNAL_STORAGE` (maxSdk 32) used to read every PDF on the volume | Removed; no storage permissions at all |
| 3 | `android:requestLegacyExternalStorage="true"` — ignored on API 30+, misleading on review | Removed |
| 4 | Library indexed the whole device through MediaStore, which only worked because of #1 | Replaced with Storage Access Framework folder grants (`scan/DocumentAccess.kt`, `scan/SafScanner.kt`) |
| 5 | On launch, the app demanded "Grant full access" via a settings deep link | Now asks the user to pick a folder (`ACTION_OPEN_DOCUMENT_TREE`) |
| 6 | Rows indexed under the old permission become unreadable after the change | Auto-retired on refresh: `PdfRepository.refresh` tombstones `SOURCE_TREE` rows when no grants remain, and always tombstones `SOURCE_LEGACY_MEDIA` |

## Verified

| Requirement | Status |
|---|---|
| Target API level ≥ 36 (required since 31 Aug 2026) | `targetSdk 37` |
| Declared permissions | **none** |
| 16 KB page-size compatible native libs (Play requirement) | verified below |
| `android:exported` set on every component with an intent filter | yes, `MainActivity` only |
| Cleartext traffic | not enabled (default off) |
| Backup rules | declared (`data_extraction_rules`, `backup_rules`) |
| Launcher icon | adaptive, monochrome layer included (themed icons, Android 13+) |
| Debuggable in release | `debuggable false` (release build type) |

## Still to do before the scanner can be published

- [ ] Add `CAMERA` permission + runtime prompt (scan feature only)
- [ ] `INTERNET` + `ACCESS_NETWORK_STATE` for AdMob — with a Data Safety declaration
- [ ] AdMob UMP consent flow (EEA/UK/US state signals) before any ad request
- [ ] Play Billing **9.x** (v8 is the minimum from 31 Aug 2026)
- [ ] Privacy policy URL + `app-ads.txt` at the domain root (GitHub Pages user site)
- [ ] Data Safety form: ad ID, IP, diagnostics, purchase history
- [ ] Ads declaration = "contains ads"
- [ ] Content rating questionnaire (Everyone / 3+)
- [ ] 512×512 store icon, feature graphic, screenshots
- [ ] Upload key + Play App Signing (the current APK uses the debug key on purpose)
- [ ] Closed test: 12 testers / 14 continuous days (new personal developer accounts)

## Notes

The frozen RePDF 1.0.0 APK in `repdf archive/` keeps the old all-files behaviour
and is **not** publishable. It is archived as a finished test build only.
