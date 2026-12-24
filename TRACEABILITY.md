# Requirement Traceability

Updated: 2026-12-24. Evidence means an observed test run or a manual device check.
Code presence alone is not counted as verified.

Status legend:
- **Verified** — implemented and checked by a test or an observed device run.
- **Partially verified** — main logic is tested or observed, but part of the behavior was not exercised.
- **Not verified end-to-end** — implemented, but the full platform flow was not run in this environment.
- **Deferred / limitation** — not implemented or blocked by a documented reason.

## Environment and verification runs

| Check | Command / device | Result |
|---|---|---|
| Debug build + unit tests | `./gradlew assembleDebug testDebugUnitTest` | Passed. 46 unit tests in 8 classes. APK at `app/build/outputs/apk/debug/app-debug.apk`. |
| Device tests | `./gradlew connectedDebugAndroidTest` on Xiaomi M2101K6P, Android 16 (API 36) | Passed. 11 tests: UI (2), Room repository (6), provider boundaries (3). |
| Manual device run (debug build) | Debug APK installed on M2101K6P, Android 16 | Fresh launch opens Android Settings for All files access; Back shows the permission gate (no Folder Access or Indexed Media). After granting access, the app scanned Internal shared storage automatically (46.1 GB, 1890 files, 94 folders, 2 issues) and opened the folder tree. Settings from the tree shows Auto, Dark, White, Black (AMOLED); Black (AMOLED) showed a pure black background with a dark card; Auto stayed selectable. No crashes in logcat. |
| Manual device run (R8 release build, debug-signed for testing) | Release APK (1.56 MB) installed on M2101K6P, Android 16 | Fresh install opened the All files access Settings gate. After `appops set ... MANAGE_EXTERNAL_STORAGE allow`, the app auto-scanned 46.1 GB (1890 files, 94 folders, 2 issues) and opened the tree. Theme switch persisted after a force-stop. The saved tree reopened after restart. Issues dialog showed exact paths. The Download folder opened. No crash entries in logcat. |
| Manual device run (earlier build) | Debug APK installed on M2101K6P, Android 16 | Read-only MediaStore scan (temporary permission grant, revoked after): 600 MB, 666 files, 23 folders. Navigation into `DCIM > Camera`, treemap render, file inspection, selection bar, and delete review dialog observed. Restart showed cached last scan. Revoking media permission showed the cached-results warning. No crashes in logcat. |
| Release build | Done by the owner with `built_version.bat` + `signing.init.gradle` | `assembleRelease` and `bundleRelease` succeeded in agent runs before signing. R8 shrinking reduced the APK from 8.1 MB to 1.56 MB and the AAB from 7.8 MB to 3.38 MB. Release signing and Play upload are owner tasks. |

## Functional requirements

| ID | Status | Evidence / notes |
|---|---|---|
| FR-001 Storage overview | Verified | `AppUiTest.overviewShowsModesWithoutBroadPermissionPrompt`; device overview showed device capacity, scan modes, and last scan with timestamp, totals and status. |
| FR-002 Folder-size listing | Verified | `EntrySorterTest` (descending default, deterministic ties); `ScanEngineTest` sizes/counts; device list showed folders ordered by size. |
| FR-003 Proportional usage indicator | Partially verified | `SizeFormatterTest` covers clamped proportion and zero/unknown guards. Bars are drawn from the same value in `BrowserScreen`. Bar pixel lengths were not measured in a UI test. |
| FR-004 Directory navigation | Verified | Device: opened `DCIM`, breadcrumb showed `Indexed media > DCIM`, then `DCIM > Camera`. `AppUiTest` checks Back returns to overview. |
| FR-005 Item counts | Verified | `ScanEngineTest.nestedTreeAggregatesWithoutDoubleCounting`; device showed `666 files, 23 folders` and per-folder counts. |
| FR-006 Scan and refresh | Partially verified | Scan, progress state and refresh are implemented and a real scan ran on device. Cancellation is unit-tested (`cancellationDiscardsSessionAndNeverFinalizes`), but the Cancel button was not pressed during a long device scan. |
| FR-007 Least-privilege operation | Overridden by product owner | Per ADR-012/ADR-013, All files access is required and requested on first launch on Android 11+. The app shows an unsupported message on Android 8-10. The manifest declares only `MANAGE_EXTERNAL_STORAGE`. |
| FR-008 SAF user-selected access | Removed from UI (ADR-013) | `SafStorage` and `AccessManager` SAF helpers remain in the data layer and `ProvidersInstrumentedTest.safRejectsHandlesOutsideGrantedTree` covers the handle boundary. No UI or ViewModel path uses SAF. |
| FR-009 Optional broad access | Removed as optional (ADR-013) | All files access is now required, not optional. First-launch Settings request, grant, auto-scan and resume recheck were observed on device (debug and R8 release builds). |
| FR-010 Coverage and limitations | Verified | Scope description is stored with each session and shown in overview/browser. Partial status, lower-bound labels and issue count are tested (`ScanEngineTest`, `StorageRepositoryInstrumentedTest`) and visible on device. |
| FR-011 File inspection | Verified | Device Camera folder listed file name, type (`JPG`), modified time and size. No file contents are opened. |
| FR-012 File selection for deletion | Verified | Device: checkbox selection showed `1 file(s) selected`, and the review dialog showed the exact file name, `3.35 MB`, and `1 file(s), 3.35 MB total`. `DeleteSelectedFilesUseCaseTest` covers validation. |
| FR-013 Safe deletion | Partially verified | SAF document delete, MediaStore user-consent request (`MediaStore.createDeleteRequest` on API 30+), and guarded filesystem delete are implemented and routed by `AndroidDeletionPort`. Outcomes are tested with fakes. The review/confirm UI was observed on device; actual deletion was not executed on the user's real media. |
| FR-014 Post-deletion refresh | Verified | `StorageRepositoryInstrumentedTest.markEntriesDeletedUpdatesAncestorsAndMarksSessionStale` checks row removal, ancestor totals, session totals and stale flag. Result dialog offers Rescan. Real-device deletion was not executed. |
| FR-015 Multiple storage volumes | Partially verified | `FileSystemVolumes` lists all mounted volumes (internal, SD card, USB, other) with `StorageManager` on Android 11+ and falls back to primary storage. Volume chips at the top of the tree switch between volumes and open a saved tree or scan a new one. `VolumeNamingTest` covers labels (Internal Storage, SD Card, USB, other, fallback); device showed the Internal Storage chip. No SD card or USB hardware was connected for an end-to-end test. |
| FR-016 Local persistence | Verified | Room tests; device restart showed `Last scan`, `Indexed media`, `Measured: 600 MB in 666 files and 23 folders`, `Complete`. |
| FR-017 Search and sorting | Verified | `EntrySorterTest` (size, name, type, case-insensitive filter); filtering and sort chips are implemented in the browser. Only default sort was used in the device check. |
| FR-018 Treemap | Partially verified | `TreemapLayoutTest` checks proportional areas, no overlap, bounds, zero items and deterministic order; `ExtensionBreakdownTest` (7 tests) checks extension grouping, size ordering, label handling and the "Other" cap. The treemap now shows file-extension groups with a color legend instead of folder tiles; it is computed only when the Treemap view is shown. The updated treemap UI was not viewed on a device yet. |
| FR-019 Cancellation and resilience | Partially verified | Unit tests cover cancellation (session discarded, no finalize), unreadable child folder, duplicate/cycle handles, unknown size, and root failure. Cancel button was not pressed on a long device scan. |
| FR-020 Permission/access management | Verified | First launch opens All files Access Settings (ADR-012); permission gate with retry stays if declined; `AppUiTest` covers the gate; resume recheck observed on device. The Access screen and media permission prompt were removed with ADR-013. |

## Non-functional requirements

| ID | Status | Evidence / notes |
|---|---|---|
| NFR-001 No root | Verified | No root calls, shell commands, hidden APIs or exploits in source or manifest. |
| NFR-002 Permission minimization | Overridden by product owner | Manifest declares only `MANAGE_EXTERNAL_STORAGE` (plus AndroidX-generated `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`). Media read permissions were removed in 1.0.1. Per ADR-012/ADR-013, All files access Settings opens on first launch (Android 11+). See override notes below. |
| NFR-003 Scan performance | Partially verified | Scan work runs on `Dispatchers.Default`/`IO`; readers use `Dispatchers.IO`. Real MediaStore scan of 666 files finished in a few seconds with responsive UI. Large-tree profiling was not done. |
| NFR-004 Memory efficiency | Partially verified | Iterative DFS stack, entry batches of 200, MediaStore per-folder queries, treemap only draws current folder children. Memory was not profiled on a very large tree. |
| NFR-005 Accuracy and transparency | Verified | `SizeFormatterTest.format_unknownIsNotZero`, `ScanEngineTest.unknownSizeIsNotZeroAndMarksParentsIncomplete`, partial labels on device. |
| NFR-006 Reliability | Verified | Failed/cancelled root scans discard rows and keep the last completed snapshot (`ScanEngineTest`, `StorageRepositoryInstrumentedTest`); revocation handled on device. |
| NFR-007 Privacy | Verified | No `INTERNET` permission, no network code, no analytics SDK, no file content reads. Scans stay in the local Room database. |
| NFR-008 Accessibility | Partially verified | Clickable rows have action labels, checkboxes have descriptions, treemap exposes a content description and the list view is the accessible alternative. TalkBack and font scaling were not tested. |
| NFR-009 Compatibility | Partially verified | minSdk 26, compile/target 36. Tested on Android 16 (API 36) device only. Android 8, 10 and 11 were not available for testing. |
| NFR-010 Maintainability | Verified | `core`, `domain`, `data`, `ui` packages; domain has no Android imports; provider and deletion boundaries isolated. |

## Security and privacy requirements

| ID | Status | Evidence / notes |
|---|---|---|
| SEC-001 No bypass | Verified | Only SAF, MediaStore, and granted All files access are used. |
| SEC-002 No `MANAGE_EXTERNAL_STORAGE` at launch | Overridden by product owner | Original rule replaced by ADR-012: first launch opens Android Settings for All files access on Android 11+. The user still enables it in Settings; the request is recorded and not repeated. Verified on device (debug and R8 release builds). |
| SEC-003 Play policy compliance | Partially verified | `targetSdk` 36, manifest declares only `MANAGE_EXTERNAL_STORAGE`, and media permissions were removed in 1.0.1. Play Console still requires the Sensitive app permissions → All files access declaration and a demo video link; approval is not assumed. See `PlayStore/play-console-notes.md`. |
| SEC-004 Delete only after confirmation | Verified | Single tap only selects. Review dialog requires a separate `Delete N file(s)` tap (observed on device; unit tests cover confirmation data). |
| SEC-005 Delete only selected files, no recursive folder delete | Verified | `DeleteSelectedFilesUseCaseTest` (folders skipped, per-target outcomes, no invented success); SAF deletes one document handle; filesystem delete rejects directories and symlinks; repository ignores non-file ids. |
| SEC-006 No external transmission | Verified | No network permission or network code. |
| SEC-007 No secrets in VCS | Verified | `.gitignore` excludes keystores, `keystore.properties`, build output and `dist/`. No secrets committed. |
| SEC-008 Validate grants and handles | Verified | `SafUris.belongsToTree`, MediaStore authority check, filesystem canonical-path containment and name match. `ProvidersInstrumentedTest.safRejectsHandlesOutsideGrantedTree`. |
| SEC-009 No path logging in production | Verified | Source search found no log calls with file names or paths. |
| SEC-010 Storage removal / revocation / provider errors | Verified | Revocation warning observed on device; provider exceptions become issues or `accessLost`; `ProvidersInstrumentedTest` covers no-crash behavior. |

## Acceptance tests

| ID | Status | Evidence / notes |
|---|---|---|
| AT-001 Fresh install without broad-access prompt | Overridden by product owner | Per ADR-012, a fresh install on Android 11+ now opens All files access Settings on first launch. |
| AT-002 Scan an explicitly selected SAF directory tree | Removed from UI (ADR-013) | SAF provider code remains in the data layer; no UI path starts the picker. |
| AT-003 Correct sizes and proportional bars for fixture tree | Verified | `ScanEngineTest`, `SizeFormatterTest`, `EntrySorterTest`. Visual bar length not pixel-measured. |
| AT-004 Directory navigation and breadcrumb/back | Verified | Device navigation + `AppUiTest`. |
| AT-005 File and folder counts match fixture | Verified | `ScanEngineTest` + device MediaStore totals. |
| AT-006 Progress, cancellation, partial failure states | Partially verified | Progress and partial labels observed; cancellation tested in unit tests; cancel button not pressed on device. |
| AT-007 Broad access opt-in and state | Overridden by product owner | All files access is required (ADR-012/ADR-013). First-launch Settings request, grant, auto-scan and resume recheck observed on device (debug and R8 release builds). |
| AT-008 Deletion requires confirmation and correct API | Partially verified | Review dialog observed on device; provider routing unit-tested; actual platform deletion and MediaStore consent not executed. |
| AT-009 Denied deletion is not success | Verified | `DeleteSelectedFilesUseCaseTest` denial and missing-outcome cases. |
| AT-010 Cached results survive restart with timestamp/staleness | Verified | Device restart showed last scan; Room tests. |
| AT-011 Large fixture does not freeze UI or grow memory unbounded | Partially verified | 666-file MediaStore scan stayed responsive; batching and iterative traversal implemented; large-scale profile not done. |
| AT-012 No path/content transmission | Verified | No `INTERNET` permission or network code; manifest inspection. |
| AT-013 Treemap area and list proportions match totals | Partially verified | `TreemapLayoutTest` and `ExtensionBreakdownTest` cover proportional area and extension totals; the extension-group treemap was not yet checked on a device. |
| AT-014 Revoked access, unavailable volume, provider exceptions | Verified | Device media revocation warning; `ProvidersInstrumentedTest`; no crashes in logcat. |

## Product-owner overrides

- **ADR-014 (2026-12-24):** Version identity moved to `app/build.gradle.kts` (`versionName` 1.0.2, `versionCode` 5), `compileSdk`/`targetSdk` 36 (Play requirement), target API 36, R8 code and resource shrinking for release (APK 1.56 MB, AAB 3.38 MB), `ndk.debugSymbolLevel = "FULL"`, PNG launcher icons from `icon.png`, and removal of unused `READ_EXTERNAL_STORAGE` / `READ_MEDIA_*` permissions from the manifest so Play does not request photo/video declarations.
- **ADR-013 (2026-12-24):** Folder Access (SAF) and Indexed Media were removed from the app UI and flow. The app now requires All files access, auto-scans and opens the tree when access is granted, and has a Settings screen with theme options (Auto, Dark, White, Black (AMOLED)). Requirements FR-007, FR-008, FR-009, AT-002, and AT-007 that describe SAF/MediaStore/optional broad access no longer describe the product scope.
- **ADR-012 (2026-12-24):** The product owner asked for the All files access request on first open because storage analysis is the core feature. This overrides SEC-002, the launch part of NFR-002, and AT-001. The original requirement text in `SRS.md` and `AGENT_PROMPT.md` is kept unchanged for history. The app opens Android Settings on first launch on Android 11+, does not repeat the request, and keeps a permission gate with a retry button if access is declined. ADR-013 later removed the SAF and indexed-media fallback.

## Known limitations and deferred items

- The All files access gate, grant, auto-scan and tree open were verified on device (debug and R8 release builds). SAF picker flow (removed from UI), MediaStore consent dialog and real file deletion were not executed on a device in this session (device state and user files were preserved).
- Removable volume discovery was not tested with physical SD card or USB hardware; volume chips were only observed with Internal Storage.
- Only Android 16 (API 36) was tested; minimum Android 8 (API 26) and Android 11 were not.
- Release signing and Play Console upload are intentionally left to the user.
- Google Play approval for `MANAGE_EXTERNAL_STORAGE` is not assumed. The All files access declaration and demo video are still open owner tasks (see `PlayStore/play-console-notes.md`).
- Sizes are logical byte lengths from provider metadata; physical allocation, hard links, sparse files and provider deduplication are not represented.
- Legacy MediaStore provider code remains in the data layer; no UI path uses it, so media-only files are not a separate scope.
- Scan efficiency for very large directory trees and TalkBack/font-scale accessibility were not profiled or tested.
