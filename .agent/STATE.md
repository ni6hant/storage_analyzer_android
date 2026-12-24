# Agent Implementation State

## Project status
- **Phase:** App focused on All files access only (ADR-013); permission gate, auto-scan/auto-open tree, Settings with themes.
- **Overall status:** Complete for documented scope. Known unverified platform flows are listed in `TRACEABILITY.md`.
- **Build status:** `./gradlew assembleDebug testDebugUnitTest` passes. Debug APK at `app/build/outputs/apk/debug/app-debug.apk`.
- **Test status:** 34 JVM unit tests pass; 11 instrumentation/UI tests pass on Xiaomi M2101K6P (Android 16, API 36).
- **Release build:** Not run. Per user instruction, the user builds and signs releases manually with `built_version.bat`.

## Completed work
- Single `:app` Android project: Kotlin 2.0.21, Compose BOM 2025.05.00 + Material 3, AGP 8.10.1, Gradle 8.11.1 wrapper, compile/targetSdk 35, minSdk 26, Room 2.7.1 (KSP 2.0.21-1.0.28), DataStore 1.1.7.
- Core/domain: models, size formatter, entry sorter, squarified treemap layout, capability mapper, iterative cancellable scan engine with batching/issue tracking/cycle detection, deletion use case.
- Data: Room entities/DAOs/repository (snapshots, entries, issues, granted trees), DataStore preferences, AccessManager, SAF provider, MediaStore virtual-tree provider, broad filesystem provider, Android deletion port with MediaStore consent support.
- UI: single-activity Compose app with permission gate / Overview, Browser (list + treemap + breadcrumbs + filter/sort + file selection), Settings (theme: Auto, Dark, White, Black (AMOLED)), deletion review/result dialogs, progress/partial/stale/empty states. Access screen, Folder Access (SAF) and Indexed Media were removed from the UI/flow.
- Tests: unit tests for all pure logic (including volume naming); instrumented Room repository tests; provider boundary tests; Compose UI tests for the permission gate and Settings.
- Docs: README updated, `TRACEABILITY.md` added, ADR-006..011 added to `ARCHITECTURE.md`, status added to `IMPLEMENTATION.md`.

## Verification evidence
- `./gradlew assembleDebug testDebugUnitTest`: passed (CapabilityMapper 5, DeleteSelectedFilesUseCase 5, EntrySorter 5, ScanEngine 9, SizeFormatter 5, TreemapLayout 5 = 34).
- `./gradlew connectedDebugAndroidTest`: passed on M2101K6P Android 16 (AppUiTest + StorageRepositoryInstrumentedTest + ProvidersInstrumentedTest = 11).
- Volume selector check (debug APK, Android 16, all files access granted): the tree screen showed an "Internal Storage" chip at the top; no SD card or USB hardware was connected, so switching to removable volumes was not exercised. `VolumeNamingTest` (5 tests) passed.
- ADR-013 device check (debug APK, fresh data, Android 16): launch opened Android Settings for All files access; Back showed the permission gate with no Folder Access or Indexed Media. After access was granted, the app auto-scanned Internal shared storage (46.1 GB, 1890 files, 94 folders, 2 issues) and opened the folder tree. Browser Settings opened the Settings screen with Auto, Dark, White, Black (AMOLED). A screenshot after selecting Black (AMOLED) showed a pure black background. Auto was selected again afterwards. No fatal exceptions.
- Manual device check (debug APK, before ADR-012): fresh launch shows no permission prompt; MediaStore scan with temporary adb grant produced 600 MB, 666 files, 23 folders; opened `DCIM > Camera`; treemap rendered same item count; selected one file; review dialog showed exact name and 3.35 MB; after force-stop/restart the last scan was still shown; revoking media permission showed the cached-results warning; no fatal exceptions. App data cleared and media permissions revoked afterwards. One real photo was never deleted.

## Important decisions
- Scan session row is inserted only on successful finalization; cancelled/failed scans discard rows and keep the last completed snapshot.
- MediaStore is a virtual folder tree (`mediastore://dir/...`) and is labelled as indexed media only, not a full folder scan.
- All files access is required on Android 11+ (product-owner overrides ADR-012/ADR-013). First launch opens Android Settings for All files access; a DataStore flag prevents a repeat. If declined, a permission gate with a retry button stays. When granted, the app scans the primary volume and opens the tree when done; later launches open the last saved tree at once. Android 8-10 show an unsupported message. SAF/MediaStore provider code and tests remain in the data layer but no UI/ViewModel path uses them.
- Unknown file size is `null`, never zero; affected ancestors are marked incomplete and scans become `PARTIAL`.
- UI navigation uses a sealed `Screen` state + BackHandler (no Navigation Compose dependency).
- Template root name `BihariLudo` and `:engine` include were removed from `settings.gradle.kts`; user's root plugin versions, `gradle.properties`, `built_version.bat` and `signing.init.gradle` were kept.

## Next concrete tasks
- Manual user verification of flows that could not be automated: SAF folder picker + scan + delete, All files access grant + volume scan, MediaStore consent delete on a test file, removable SD card.
- Optional hardening: test on Android 8/10/11, profile very large trees, TalkBack/font-scale review.
- Release build/signing is owned by the user.

## Known limitations / unverified
- SAF picker end-to-end, All files grant (toggle) flow, MediaStore consent deletion, real deletion on device, removable volumes (SD card/USB) end-to-end, Android 8-11 compatibility were not exercised. The first-launch Settings request itself was verified on device.
- MediaStore deletion on Android 8-10 is intentionally not offered (reported as unsupported).
- Google Play policy approval for `MANAGE_EXTERNAL_STORAGE` is unresolved and not assumed.
- Size figures are logical lengths, not physical disk allocation.
- No automated UI test covers Browser/treemap/delete dialog interaction; those were checked manually on device only.
