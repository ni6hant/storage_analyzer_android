# Implementation Plan

## Implementation status (2026-12-24)

All milestones M0-M9 are implemented for the initial release. Current version: `versionName` 1.0.2, `versionCode` 5 (`app/build.gradle.kts`). Authoritative evidence per requirement is in [TRACEABILITY.md](TRACEABILITY.md) and the current checkpoint is in [.agent/STATE.md](.agent/STATE.md).

> **Note for new readers:** the milestones below are the original plan, kept for history. The product owner changed the scope in ADR-012, ADR-013 and ADR-014 (`ARCHITECTURE.md`): the app now uses All files access only, opens the All files access Settings page on first launch, auto-scans and opens the tree, removes SAF/MediaStore from the UI and the media permissions from the manifest, targets API 36, and ships with R8 shrinking. Where a completion criterion below conflicts with those ADRs, the ADR is current.

- **Build:** `./gradlew assembleDebug testDebugUnitTest` passes; 39 unit tests in 7 classes pass.
- **Device:** `./gradlew connectedDebugAndroidTest` passed on a Xiaomi M2101K6P (Android 16); 11 instrumentation/UI tests pass.
- **Manual device check (debug):** All files access gate on first launch, auto-scan and auto-open tree (46.1 GB, 1890 files, 94 folders, 2 issues), theme switching (Black AMOLED showed a black background), issues dialog with paths, Download folder, last saved tree on restart; no crash.
- **R8 release check (signed with debug key):** the 1.56 MB release APK ran the same flows on the test phone (theme persisted after force-stop, saved tree reopened, issues dialog paths, no crash entries).
- **Play Store:** target API 36, manifest media permissions removed in 1.0.1, mapping file copied to `dist/`; Play Console upload and the All files access form + demo video are owner tasks (see `PlayStore/play-console-notes.md`).
- **Not verified end-to-end:** SAF picker flow (removed from UI), MediaStore consent deletion (removed from UI), real file deletion on device, removable volumes (SD card/USB), Android 8-11.
- **Release signing:** done only by the project owner with `built_version.bat` + `signing.init.gradle`.

## Development strategy

Implement in dependency order. Each milestone below defines the work expected of the coding agent.

## Milestone 0 — Repository and environment reconnaissance

**Objective:** Understand the existing repository and validate the Android toolchain before changing files.

**Prerequisites:** Access to the project workspace.

**Scope / expected files:**
- Inspect Git state/history, existing files, Gradle wrapper, Android Studio/SDK availability.
- Determine OS, JDK, Gradle, Android Gradle Plugin compatibility, installed SDK platforms, emulator/device availability.
- Create `.gitignore` if missing, without overwriting existing user rules.
- Record initial decisions in `.agent/STATE.md`.

**Dependencies:** None.

**Tests / verification:**
- Confirm existing project builds before modification if it is an Android project.
- Confirm toolchain versions and SDK availability.

**Completion criteria:**
- Existing user changes preserved.
- Toolchain and repository state recorded.
- Any genuine blocker documented.

## Milestone 1 — Project skeleton and build foundation

**Objective:** Establish a minimal buildable native Android application.

**Expected files/components:**
- Gradle Kotlin DSL configuration.
- App module and manifest.
- Kotlin application entry point.
- Compose theme and empty navigation/screen shell.
- Initial dependency/version catalog if appropriate.

**Dependencies:** Milestone 0.

**Tests / verification:**
- Clean debug build.
- Install and launch on emulator/device where available.
- Confirm no broad storage access is requested at startup.

**Completion criteria:**
- App builds and launches.
- Dependency versions are compatible and documented.
- No unnecessary permissions or network dependencies are present.

## Milestone 2 — Domain models and storage capability abstraction

**Objective:** Define stable domain contracts before implementing provider-specific traversal.

**Expected components:**
- Storage location, entry, scan session, scan issue, access capability, deletion request/result models.
- `StorageProvider` interface and repository boundary.
- Central access capability evaluator.
- Error/result taxonomy.

**Dependencies:** Milestone 1.

**Tests / verification:**
- Unit tests for model invariants, size formatting, aggregation semantics, and capability mapping.
- Verify unknown size is not conflated with zero.

**Completion criteria:**
- Provider-specific APIs are isolated behind testable interfaces.
- The domain layer does not depend on Compose.

## Milestone 3 — Least-privilege SAF scanning

**Objective:** Deliver useful directory analysis through user-selected directory access.

**Expected components:**
- SAF directory picker integration.
- Persisted URI permission management.
- SAF provider enumeration.
- Bounded scan pipeline, progress, cancellation, issue reporting.
- Initial directory list and navigation.

**Dependencies:** Milestone 2.

**Tests / verification:**
- Unit tests using fake provider.
- Instrumentation tests for selecting, reopening, and revoking a tree.
- Test unreadable/disappearing entries and cancellation.
- Test nested directories and known fixture sizes.

**Completion criteria:**
- User can select a directory and scan accessible descendants without broad storage permission.
- Scope and limitations are visible.
- Scan does not block the UI.

## Milestone 4 — Persistence and scan lifecycle

**Objective:** Preserve the last successful scan and make scan state robust across process recreation.

**Expected components:**
- Room entities/DAOs and migrations.
- DataStore preferences.
- Snapshot lifecycle and stale-result indication.
- Batch persistence and old-snapshot retention policy.

**Dependencies:** Milestone 3.

**Tests / verification:**
- Database tests for complete, partial, cancelled, and failed sessions.
- Migration tests where applicable.
- Restart/reload tests.

**Completion criteria:**
- Last successful scan is recoverable.
- In-progress/failed scan cannot overwrite a valid snapshot as if complete.
- Timestamp and scan scope are shown.

## Milestone 5 — Overview, folder browser, and visualization

**Objective:** Implement the core user experience shown in the references.

**Expected components:**
- Storage overview.
- Ranked folder list with proportional bars and item counts.
- Breadcrumb/current-path navigation.
- File listing and sorting.
- Treemap view.
- Empty, loading, partial, and error states.
- Accessibility semantics and list alternative.

**Dependencies:** Milestone 3; persistence from Milestone 4 recommended.

**Tests / verification:**
- Compose UI tests for navigation, sorting, and state rendering.
- Test bar/treemap proportionality against deterministic fixture data.
- Test large lists and font scaling.

**Completion criteria:**
- User can navigate from selected root into child directories.
- Folder sizes and counts are correctly labelled.
- List and treemap represent the same measured dataset.
- Incomplete scans are not visually presented as complete.

## Milestone 6 — Optional broad access and volume discovery

**Objective:** Add optional broad shared-storage traversal only if it is viable for the intended distribution.

**Expected components:**
- Pre-permission disclosure screen.
- Settings intent and resume-state recheck for All files access.
- Filesystem provider guarded by actual access capability.
- Storage volume discovery and removable volume handling where supported.
- Policy/distribution note in release documentation.

**Dependencies:** Milestones 2–5.

**Tests / verification:**
- Test declining, granting, and revoking special access.
- Test unsupported/protected locations.
- Test removable volume removal if hardware is available.
- Verify manifest does not declare unnecessary permissions.
- Review current Google Play policy before release.

**Completion criteria:**
- Limited mode remains useful when broad access is denied.
- Broad mode is not enabled without explicit user action in Android Settings. (Per ADR-012, the Settings screen now opens automatically on first launch; the user still turns the permission on.)
- Coverage disclosure is accurate.
- If policy/distribution is unresolved, feature remains disabled or behind a documented build decision.

## Milestone 7 — File deletion

**Objective:** Let users delete explicitly selected accessible files safely.

**Expected components:**
- Selection state and review UI.
- Provider-specific delete capability.
- SAF delete implementation.
- MediaStore deletion consent flow for applicable media.
- Optional filesystem delete path when broad access permits.
- Per-item result handling and cache invalidation.

**Dependencies:** Milestones 2, 3, and 5; broad access path only for filesystem-specific operations.

**Tests / verification:**
- Unit tests for selection validation and partial outcomes.
- Instrumentation tests for user consent and deletion denial.
- Verify unrelated files remain untouched.
- Verify UI does not claim deletion when operation fails.

**Completion criteria:**
- No deletion without explicit confirmation.
- Deletion is scoped to exact selected handles.
- Success/failure is accurately reported.
- Results are refreshed or marked stale.

## Milestone 8 — Hardening, compatibility, and performance

**Objective:** Validate behavior across realistic device conditions and large directory trees.

**Expected components:**
- Performance optimizations supported by measurements.
- Error-state polish.
- Background execution strategy if required by observed scan duration.
- Memory bounds and database tuning.
- Accessibility and localization readiness.

**Dependencies:** Milestones 1–7.

**Tests / verification:**
- Large fixture scan and memory profiling.
- Minimum and modern Android version checks.
- Physical-device SAF/provider testing.
- Regression suite.
- Security/privacy review.

**Completion criteria:**
- No known main-thread I/O.
- Scan cancellation and failure recovery work.
- Critical workflows pass on target devices.
- Limitations are documented.

## Milestone 9 — Release readiness and final verification

**Objective:** Produce a reproducible, honest release candidate.

**Expected components:**
- Updated README and technical docs.
- Requirement traceability matrix.
- Release build configuration.
- Permission/distribution declaration notes.
- Final local Git checkpoint.

**Dependencies:** All prior milestones.

**Tests / verification:**
- Build debug and release variants.
- Run unit, integration, and UI tests available in the environment.
- Verify acceptance tests AT-001 through AT-014.
- Inspect manifest and dependency list.
- Confirm no secrets or remote Git configuration.

**Completion criteria:**
- Every requirement is classified with evidence.
- Known limitations and untested environments are disclosed.
- Build/test results are recorded.
- No publication or upload occurs without explicit authorization.

## Requirement-to-milestone mapping

| Requirements | Primary milestone |
|---|---|
| FR-001 to FR-006 | 3, 5 |
| FR-007 to FR-010 | 3, 6 |
| FR-011, FR-017, FR-018 | 5 |
| FR-012 to FR-014 | 7 |
| FR-015 | 6 |
| FR-016 | 4 |
| FR-019, FR-020 | 3, 6, 8 |
| NFR / SEC | All; final audit in 8–9 |

## Final verification checklist (status as of 1.0.2)

- [x] Directory sizes and counts match test fixtures.
- [x] Inaccessible descendants produce partial/incomplete status.
- [x] List, breadcrumb, and treemap navigation work.
- [x] Scan cancellation preserves last successful snapshot (unit test).
- [x] Deletion requires confirmation and respects provider authorization.
- [x] Denied/failed deletion is not reported as success (unit test).
- [x] Permission state is rechecked after returning from Settings (device check).
- [x] Unit, integration, UI, and available device tests are recorded.
- [x] Git remains local, no remote is configured, and no secrets are committed.
- [ ] Fresh install has no broad permission prompt — overridden by ADR-012: fresh install opens All files access Settings (verified on device).
- [ ] SAF folder selection and persistent grant work — removed from UI by ADR-013; provider boundary tests exist.
- [ ] Large scan does not freeze UI or exhaust memory — only a 1890-file device scan observed; large-tree profiling not done.
- [ ] Real deletion on device, removable volumes, and Android 8-11 were not exercised.
- [ ] Play Store: upload 1.0.2 AAB (versionCode 5), fill All files access form, add demo video link, host privacy policy (owner tasks).
