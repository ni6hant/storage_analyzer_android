# Agent Implementation State

Last updated: 2026-12-24. Keep this file short and current; update it after each meaningful change.

## Project status
- **Phase:** Release-ready for initial Play Store upload. App uses All files access only (ADR-012, ADR-013, ADR-014).
- **Version:** `versionName` 1.0.2, `versionCode` 5. Source of truth: `app/build.gradle.kts` (`android.defaultConfig`). `gradle.properties` `bihari.versionCode`/`bihari.versionName` are unused template keys.
- **Overall status:** Complete for documented scope. Known unverified platform flows are listed in `TRACEABILITY.md`.
- **Build status:** `./gradlew assembleDebug testDebugUnitTest` passes. Debug APK at `app/build/outputs/apk/debug/app-debug.apk`.
- **Test status:** 46 JVM unit tests in 8 classes pass; 11 instrumentation/UI tests in 3 classes pass on Xiaomi M2101K6P (Android 16, API 36).
- **Release build:** Done only by the user with `built_version.bat` (gitignored; reads versions from `app/build/outputs/apk/release/output-metadata.json` and copies APK, AAB and `mapping.txt` to `dist/`). Latest `dist/` files: `Storage_Analyzer-1.0.2.{apk,aab}` and `Storage_Analyzer-1.0.2-mapping.txt`. Do not run the signing build or edit keystore paths.

## How to work with this repo (next agent: read this first)
- **Bump version:** edit `versionCode` and `versionName` in `app/build.gradle.kts`. If `versionName` changes, rename `PlayStore/listing/release-notes-<version>.txt`, update the release-notes text, and update `Storage_Analyzer-<version>-mapping.txt` mentions in `PlayStore/README.md` and `PlayStore/play-console-notes.md`.
- **Build/test:** `./gradlew assembleDebug testDebugUnitTest` and, with a device, `./gradlew connectedDebugAndroidTest`. Use the wrapper only; system Gradle is incompatible. Windows + Git Bash environment.
- **Device:** test phone `ab082808` (Xiaomi M2101K6P, 1080×2400, Android 16). `ADB="$ANDROID_HOME/platform-tools/adb.exe"`.
- **Git:** local only, no remote. Commit each meaningful change. `icon.png`, `PlayStore/`, `dist/`, `built_version.bat`, `signing.init.gradle` are gitignored/untracked local files.
- **Play Store assets:** `PlayStore/` (local): `graphics/` (512 icon, 1024×500 feature graphic), `screenshots/` (864×1920), `raw_screenshots/`, `listing/` (title, short/full description, release notes 1.0.2), `privacy-policy/index.html`, `generate-assets.sh` (needs ImageMagick 7 `magick`), `README.md`, `play-console-notes.md` (exact Play Console answers + checklist).
- **Icons:** `app/src/main/res/mipmap-*/ic_launcher.png` and `ic_launcher_foreground.png` (PNG, adaptive foreground on white). Generated from root `icon.png`. Old vector foreground was deleted.

## Completed work
- Single `:app` Android project: Kotlin 2.0.21, Compose BOM 2025.05.00 + Material 3, AGP 8.10.1, Gradle 8.11.1 wrapper, compile/targetSdk 36, minSdk 26, Room 2.7.1 (KSP 2.0.21-1.0.28), DataStore 1.1.7, JDK 17.
- Core/domain: models, size formatter, entry sorter, squarified treemap layout, capability mapper, iterative cancellable scan engine with batching/issue tracking/cycle detection, deletion use case.
- Data: Room entities/DAOs/repository (snapshots, entries, issues, granted trees), DataStore preferences, AccessManager, `FileSystemStorage` (All files access), plus legacy `SafStorage` and `MediaStoreStorage` providers (kept, unused by UI), Android deletion port.
- UI: single-activity Compose app with All files access gate, auto-scan + auto-open tree, Browser (list + breadcrumbs + volume chips + filter/sort + file selection), Overview, Settings (theme: Auto, Dark, White, Black (AMOLED)), deletion review/result dialogs, scan issues dialog with exact paths, progress/partial/stale/empty states.
- Treemap view: blocks are file-extension groups for all files under the current folder (not folders), sorted largest first, each with a vibrant color (20-color palette) and a legend with file count and size; >20 extensions merge the smallest into "Other"; text is black or white by tile luminance. Grouping is computed in `MainViewModel.computeTreemap()` on `Dispatchers.IO`/`Default` only when the Treemap chip is pressed or a folder opens with the saved Treemap mode; `StorageRepository.filesUnder` reads the session rows and walks the subtree in memory. Tiles are not clickable. Not yet viewed on a device.
- Manifest: only `MANAGE_EXTERNAL_STORAGE` (+ AndroidX `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`). `READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO` removed in 1.0.1.
- Release config: R8 minify + resource shrink, empty `app/proguard-rules.pro`, `ndk.debugSymbolLevel = "FULL"`. Measured: APK 1.56 MB (was 8.1 MB), AAB 3.38 MB (was 7.8 MB), mapping 26 MB. AAB embeds mapping at `BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map`.
- Icons: PNG launcher icons from `icon.png` (commit `2d2fb1e`). `.gitignore` adds `.kotlin/` and `/PlayStore/`.
- Docs updated: README, ARCHITECTURE (ADR-014), TRACEABILITY, IMPLEMENTATION, SRS, AGENT_PROMPT, this file, PlayStore notes.

## Verification evidence
- `./gradlew assembleDebug testDebugUnitTest`: passes, 46 unit tests (CapabilityMapper 5, DeleteSelectedFilesUseCase 5, EntrySorter 5, ExtensionBreakdown 7, ScanEngine 9, SizeFormatter 5, TreemapLayout 5, VolumeNaming 5).
- `./gradlew connectedDebugAndroidTest`: passed earlier on M2101K6P Android 16 (AppUiTest 2, StorageRepositoryInstrumentedTest 6, ProvidersInstrumentedTest 3 = 11). Not rerun after the R8/version bump (no UI logic changed).
- `assembleRelease` and `bundleRelease`: succeeded before signing. R8 release APK signed with debug key (test only) and checked on `ab082808`: fresh install opened the All files access Settings gate; after `appops set ... MANAGE_EXTERNAL_STORAGE allow` the app auto-scanned (46.1 GB, 1890 files, 94 folders, 2 issues) and opened the tree; theme switch persisted after force-stop; saved tree reopened; issues dialog showed paths; Download folder opened; no crash log entries. The phone may still have this debug-signed release test build (old debug app/data was removed).
- Play assets spec checks (via `magick identify`): icon 512×512 8-bit sRGB, feature graphic 1024×500, screenshots 864×1920 24-bit no alpha.

## Play Console status (owner side; agent cannot see it)
- Target API must be 36 (Play rejected 35) — fixed. versionCode must increase for each upload — currently 5.
- Warnings: deobfuscation file (AAB embeds mapping; upload `dist/Storage_Analyzer-1.0.2-mapping.txt` if Play still warns); native debug symbols (only pre-stripped AndroidX `.so` files — ignore).
- Sensitive app permissions: All files access form (answers in `PlayStore/play-console-notes.md`) + demo video link still needed from owner.
- Photo/video permission error came from an older internal-testing AAB (versionCode 2 declared `READ_MEDIA_*`). Fixed in manifest since 1.0.1; owner must upload the new AAB (versionCode 5) to internal testing and deactivate/discard the old release.
- Owner still needs to: host privacy policy HTML and add URL; record the All files access demo video. Considered but not done: raise minSdk to 30.

## Important decisions
- Scan session row is inserted only on successful finalization; cancelled/failed scans discard rows and keep the last completed snapshot.
- All files access is required on Android 11+ (product-owner overrides ADR-012/ADR-013). First launch opens Android Settings for All files access; a DataStore flag prevents a repeat. If declined, a permission gate with a retry button stays. When granted, the app scans the primary volume and opens the tree when done; later launches open the last saved tree at once. Android 8-10 show an unsupported message.
- SAF/MediaStore provider code and tests remain in the data layer but no UI/ViewModel path uses them.
- Unknown file size is `null`, never zero; affected ancestors are marked incomplete and scans become `PARTIAL`.
- UI navigation uses a sealed `Screen` state + BackHandler (no Navigation Compose dependency).
- Template root name `BihariLudo` and `:engine` include were removed from `settings.gradle.kts`; user's root plugin versions, `gradle.properties`, `built_version.bat` and `signing.init.gradle` were kept.

## Next concrete tasks
- Owner: rebuild with `built_version.bat`, upload `dist/Storage_Analyzer-1.0.2.aab` (versionCode 5) to internal testing, fill All files access form + video link, host privacy policy.
- If owner asks: verify current release AAB versionCode with `bundletool` or Play Console; reinstall debug build on device after release check.
- Optional hardening: test Android 11, test with real SD card, profile very large trees, TalkBack/font-scale review.

## Known limitations / unverified
- SAF picker end-to-end, MediaStore consent deletion, real deletion on device, removable volumes (SD card/USB), Android 8-11 compatibility were not exercised. The first-launch Settings request and the R8 release flow were verified on device.
- MediaStore deletion on Android 8-10 is intentionally not offered (reported as unsupported).
- Google Play approval for `MANAGE_EXTERNAL_STORAGE` is unresolved and not assumed.
- Size figures are logical lengths, not physical disk allocation.
- No automated UI test covers Browser/treemap/delete dialog interaction; those were checked manually on device only.
