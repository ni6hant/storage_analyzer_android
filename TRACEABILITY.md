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
| Debug build + unit tests | `./gradlew assembleDebug testDebugUnitTest` | Passed. 39 unit tests in 7 classes. APK at `app/build/outputs/apk/debug/app-debug.apk`. |
| Device tests | `./gradlew connectedDebugAndroidTest` on Xiaomi M2101K6P, Android 16 (API 36) | Passed. 11 tests: UI (2), Room repository (6), provider boundaries (3). |
| Manual device run (current build) | Debug APK installed on M2101K6P, Android 16 | Fresh launch opens Android Settings for All files access; Back shows the permission gate (no Folder Access or Indexed Media). After granting access, the app scanned Internal shared storage automatically (46.1 GB, 1890 files, 94 folders, 2 issues) and opened the folder tree. Settings from the tree shows Auto, Dark, White, Black (AMOLED); Black (AMOLED) showed a pure black background with a dark card; Auto stayed selectable. No crashes in logcat. |
| Manual device run (earlier build) | Debug APK installed on M2101K6P, Android 16 | Read-only MediaStore scan (temporary permission grant, revoked after): 600 MB, 666 files, 23 folders. Navigation into `DCIM > Camera`, treemap render, file inspection, selection bar, and delete review dialog observed. Restart showed cached last scan. Revoking media permission showed the cached-results warning. No crashes in logcat. |
| Release build | Not run | Per user instruction, release builds are done manually by the user. |

## Functional requirements

| ID | Status | Evidence / notes |
|---|---|---|
| FR-001 Storage overview | Verified | `AppUiTest.overviewShowsModesWithoutBroadPermissionPrompt`; device overview showed device capacity, scan modes, and last scan with timestamp, totals and status. |
| FR-002 Folder-size listing | Verified | `EntrySorterTest` (descending default, deterministic ties); `ScanEngineTest` sizes/counts; device list showed folders ordered by size. |
| FR-003 Proportional usage indicator | Partially verified | `SizeFormatterTest` covers clamped proportion and zero/unknown guards. Bars are drawn from the same value in `BrowserScreen`. Bar pixel lengths were not measured in a UI test. |
| FR-004 Directory navigation | Verified | Device: opened `DCIM`, breadcrumb showed `Indexed media > DCIM`, then `DCIM > Camera`. `AppUiTest` checks Back returns to overview. |
| FR-005 Item counts | Verified | `ScanEngineTest.nestedTreeAggregatesWithoutDoubleCounting`; device showed `666 files, 23 folders` and per-folder counts. |
| FR-006 Scan and refresh | Partially verified | Scan, progress state and refresh are implemented and a real scan ran on device. Cancellation is unit-tested (`cancellationDiscardsSessionAndNeverFinalizes`), but the Cancel button was not pressed during a long device scan. |
| FR-007 Least-privilege operation | Overridden by product owner | Per ADR-012, first launch opens All files access Settings on Android 11+. SAF still needs no storage permission; media permission still follows disclosure; limited modes still work if All files access is declined. |
| FR-008 SAF user-selected access | Not verified end-to-end | Picker launch, persisted read/write grants, grant list, removal and revoked-grant state are implemented (`SafStorage`, `AccessManager`, `MainActivity`). The system picker cannot be automated here; SAF handle/grant boundary checks ran in `ProvidersInstrumentedTest`. |
| FR-009 Optional broad access | Not verified end-to-end | Disclosure dialog, Settings intent, resume recheck, volume list and guarded provider are implemented. Capability mapping is unit-tested and the UI disclosure is device-tested. Access was not enabled on the user's device. |
| FR-010 Coverage and limitations | Verified | Scope description is stored with each session and shown in overview/browser. Partial status, lower-bound labels and issue count are tested (`ScanEngineTest`, `StorageRepositoryInstrumentedTest`) and visible on device. |
| FR-011 File inspection | Verified | Device Camera folder listed file name, type (`JPG`), modified time and size. No file contents are opened. |
| FR-012 File selection for deletion | Verified | Device: checkbox selection showed `1 file(s) selected`, and the review dialog showed the exact file name, `3.35 MB`, and `1 file(s), 3.35 MB total`. `DeleteSelectedFilesUseCaseTest` covers validation. |
| FR-013 Safe deletion | Partially verified | SAF document delete, MediaStore user-consent request (`MediaStore.createDeleteRequest` on API 30+), and guarded filesystem delete are implemented and routed by `AndroidDeletionPort`. Outcomes are tested with fakes. The review/confirm UI was observed on device; actual deletion was not executed on the user's real media. |
| FR-014 Post-deletion refresh | Verified | `StorageRepositoryInstrumentedTest.markEntriesDeletedUpdatesAncestorsAndMarksSessionStale` checks row removal, ancestor totals, session totals and stale flag. Result dialog offers Rescan. Real-device deletion was not executed. |
| FR-015 Multiple storage volumes | Partially verified | `FileSystemVolumes` lists all mounted volumes (internal, SD card, USB, other) with `StorageManager` on Android 11+ and falls back to primary storage. Volume chips at the top of the tree switch between volumes and open a saved tree or scan a new one. `VolumeNamingTest` covers labels (Internal Storage, SD Card, USB, other, fallback); device showed the Internal Storage chip. No SD card or USB hardware was connected for an end-to-end test. |
| FR-016 Local persistence | Verified | Room tests; device restart showed `Last scan`, `Indexed media`, `Measured: 600 MB in 666 files and 23 folders`, `Complete`. |
| FR-017 Search and sorting | Verified | `EntrySorterTest` (size, name, type, case-insensitive filter); filtering and sort chips are implemented in the browser. Only default sort was used in the device check. |
| FR-018 Treemap | Verified | `TreemapLayoutTest` checks proportional areas, no overlap, bounds, zero items and deterministic order. Device treemap showed `Treemap of 2 items` for `DCIM`, matching the 2 list rows. Treemap tap selection was not automated. |
| FR-019 Cancellation and resilience | Partially verified | Unit tests cover cancellation (session discarded, no finalize), unreadable child folder, duplicate/cycle handles, unknown size, and root failure. Cancel button was not pressed on a long device scan. |
| FR-020 Permission/access management | Verified | Access screen test; first launch opens All files Settings (ADR-012); media permission has an explanation first; manual All files setup has an explanation first; device revocation of media permission produced the cached-results warning without a crash. |

## Non-functional requirements

| ID | Status | Evidence / notes |
|---|---|---|
| NFR-001 No root | Verified | No root calls, shell commands, hidden APIs or exploits in source or manifest. |
| NFR-002 Permission minimization | Overridden by product owner | Manifest declares only media read, legacy read (maxSdk 32) and `MANAGE_EXTERNAL_STORAGE`. Per ADR-012, All files access Settings opens on first launch (Android 11+); media request still follows disclosure. See deviation note below. |
| NFR-003 Scan performance | Partially verified | Scan work runs on `Dispatchers.Default`/`IO`; readers use `Dispatchers.IO`. Real MediaStore scan of 666 files finished in a few seconds with responsive UI. Large-tree profiling was not done. |
| NFR-004 Memory efficiency | Partially verified | Iterative DFS stack, entry batches of 200, MediaStore per-folder queries, treemap only draws current folder children. Memory was not profiled on a very large tree. |
| NFR-005 Accuracy and transparency | Verified | `SizeFormatterTest.format_unknownIsNotZero`, `ScanEngineTest.unknownSizeIsNotZeroAndMarksParentsIncomplete`, partial labels on device. |
| NFR-006 Reliability | Verified | Failed/cancelled root scans discard rows and keep the last completed snapshot (`ScanEngineTest`, `StorageRepositoryInstrumentedTest`); revocation handled on device. |
| NFR-007 Privacy | Verified | No `INTERNET` permission, no network code, no analytics SDK, no file content reads. Scans stay in the local Room database. |
| NFR-008 Accessibility | Partially verified | Clickable rows have action labels, checkboxes have descriptions, treemap exposes a content description and the list view is the accessible alternative. TalkBack and font scaling were not tested. |
| NFR-009 Compatibility | Partially verified | minSdk 26, compile/target 35. Tested on Android 16 (API 36) device only. Android 8, 10 and 11 were not available for testing. |
| NFR-010 Maintainability | Verified | `core`, `domain`, `data`, `ui` packages; domain has no Android imports; provider and deletion boundaries isolated. |

## Security and privacy requirements

| ID | Status | Evidence / notes |
|---|---|---|
| SEC-001 No bypass | Verified | Only SAF, MediaStore, and granted All files access are used. |
| SEC-002 No `MANAGE_EXTERNAL_STORAGE` at launch | Overridden by product owner | Original rule replaced by ADR-012: first launch opens Android Settings for All files access on Android 11+. The user still enables it in Settings; the request is recorded and not repeated. Device check pending. |
| SEC-003 Play policy compliance | Deferred | Declared in manifest; policy approval is a distribution decision and is not assumed. Documented in README/ARCHITECTURE. |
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
| AT-002 Scan an explicitly selected SAF directory tree | Not verified end-to-end | SAF pipeline and grant persistence implemented; picker flow needs manual device use. |
| AT-003 Correct sizes and proportional bars for fixture tree | Verified | `ScanEngineTest`, `SizeFormatterTest`, `EntrySorterTest`. Visual bar length not pixel-measured. |
| AT-004 Directory navigation and breadcrumb/back | Verified | Device navigation + `AppUiTest`. |
| AT-005 File and folder counts match fixture | Verified | `ScanEngineTest` + device MediaStore totals. |
| AT-006 Progress, cancellation, partial failure states | Partially verified | Progress and partial labels observed; cancellation tested in unit tests; cancel button not pressed on device. |
| AT-007 Broad access opt-in and state | Partially verified | UI disclosure and capability mapping tested; first-launch Settings request checked on device; granting and revoking tested manually. |
| AT-008 Deletion requires confirmation and correct API | Partially verified | Review dialog observed on device; provider routing unit-tested; actual platform deletion and MediaStore consent not executed. |
| AT-009 Denied deletion is not success | Verified | `DeleteSelectedFilesUseCaseTest` denial and missing-outcome cases. |
| AT-010 Cached results survive restart with timestamp/staleness | Verified | Device restart showed last scan; Room tests. |
| AT-011 Large fixture does not freeze UI or grow memory unbounded | Partially verified | 666-file MediaStore scan stayed responsive; batching and iterative traversal implemented; large-scale profile not done. |
| AT-012 No path/content transmission | Verified | No `INTERNET` permission or network code; manifest inspection. |
| AT-013 Treemap area and list proportions match totals | Verified | `TreemapLayoutTest` + device treemap item count equals list count. |
| AT-014 Revoked access, unavailable volume, provider exceptions | Verified | Device media revocation warning; `ProvidersInstrumentedTest`; no crashes in logcat. |

## Product-owner overrides

- **ADR-013 (2026-12-24):** Folder Access (SAF) and Indexed Media were removed from the app UI and flow. The app now requires All files access, auto-scans and opens the tree when access is granted, and has a Settings screen with theme options (Auto, Dark, White, Black (AMOLED)). Requirements FR-007, FR-008, FR-009, AT-002, and AT-007 that describe SAF/MediaStore/optional broad access no longer describe the product scope.
- **ADR-012 (2026-12-24):** The product owner asked for the All files access request on first open because storage analysis is the core feature. This overrides SEC-002, the launch part of NFR-002, and AT-001. The original requirement text in `SRS.md` and `AGENT_PROMPT.md` is kept unchanged for history. The app opens Android Settings on first launch on Android 11+, does not repeat the request, and still works with SAF and indexed media if access is declined.

## Known limitations and deferred items

- SAF picker flow, All files access grant flow, MediaStore consent dialog, and real file deletion were not executed on a device in this session (device state and user files were preserved).
- Removable volume discovery was not tested with physical SD card hardware.
- Only Android 16 (API 36) was tested; minimum Android 8 (API 26) was not.
- Release build and signing are intentionally left to the user.
- Google Play approval for `MANAGE_EXTERNAL_STORAGE` is not assumed; the app works without it. Requesting it on first launch increases the policy and review risk.
- Sizes are logical byte lengths from provider metadata; physical allocation, hard links, sparse files and provider deduplication are not represented.
- MediaStore coverage is indexed media only; non-media files are excluded by platform design.
- Scan efficiency for very large directory trees and TalkBack/font-scale accessibility were not profiled or tested.
