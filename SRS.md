# Software Requirements Specification (SRS)

## 1. Purpose

Specify a non-root Android application that analyzes accessible storage, presents directory sizes in navigable and visual forms, and allows users to delete selected files where platform access permits.

## 2. Requirement status and terminology

- **Confirmed:** directly supported by the user's project description or supplied screenshots.
- **Assumption:** a practical default used to make the project implementable; validate if it materially affects product direction.
- **Recommendation:** an implementation/product quality improvement, not a confirmed user demand.
- **Future:** intentionally excluded from the first release.

The screenshots show a storage root with folder sizes, item counts, proportional bars, path navigation, and refresh/scan affordances. They do not establish exact colors, branding, navigation structure, or required chart type.

### 2.1 Current product scope (as implemented, version 1.0.2 / versionCode 5)

This document is the original requirement baseline and is kept for history. The product owner changed the scope; the current behavior is:

- The app requires Android **All files access** (`MANAGE_EXTERNAL_STORAGE`) and shows an unsupported message on Android 8-10. `minSdk` is 26, `targetSdk` is 36 (ADR-012, ADR-013).
- First launch opens the Android Settings page for All files access. The request is not repeated. If access is declined, a permission gate with a retry button stays.
- When access is granted, the app auto-scans the primary volume and opens the folder tree. Later launches open the last saved tree.
- Folder Access (SAF) and Indexed Media modes were removed from the UI. Their provider code and tests stay in the data layer only.
- Volume chips switch between mounted volumes (Internal Storage, SD Card, USB, other). The Overview screen shows capacity, scan status, last scan and coverage. Settings offers Auto, Dark, White, and Black (AMOLED) themes.
- The manifest declares only `MANAGE_EXTERNAL_STORAGE`. Media read permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_*`) were removed in 1.0.1.
- Requirements FR-007, FR-008, FR-009, NFR-002 (launch part), SEC-002 and AT-001/AT-007 are overridden as recorded in `TRACEABILITY.md` and `ARCHITECTURE.md` ADR-012/ADR-013.

The requirement text below is unchanged from the original specification.

## 3. Product scope

### 3.1 Confirmed objectives

- Android application.
- Analyze storage and show folder sizes, similar in purpose to WinDirStat / SD Maid Storage Analyzer.
- No root requirement.
- Minimize permissions.
- Explain and request additional access when it is required.
- Allow file deletion.
- Display directory size information.

### 3.2 Assumptions

- **ASM-001:** Initial target is shared/internal user storage, with removable volumes included when Android exposes them.
- **ASM-002:** The first release is a local, offline utility; no account, server, analytics, ads, or cloud processing is required.
- **ASM-003:** Users can browse folder hierarchy and inspect individual files.
- **ASM-004:** The application should show both a ranked folder list and a WinDirStat-like treemap visualization. The supplied screenshots specifically evidence proportional folder bars, not a treemap; treemap is a recommended interpretation of the stated WinDirStat inspiration.
- **ASM-005:** A modern Android baseline will be selected after inspecting the build environment. Prefer a practical baseline rather than requiring the newest OS.
- **ASM-006:** Scan results are cached locally for convenience, with a timestamp and scope indicator.

### 3.3 Recommendations

- Clearly distinguish "accessible storage" from "total device storage".
- Provide a least-privilege mode and an optional broad-access mode.
- Make scan cancellable and resilient to unreadable entries.
- Use explicit confirmation and Android's user-mediated deletion APIs where required.
- Do not classify app cache or system data as deletable unless the app actually has authorized access.

## 4. Users and roles

There is one user role: the device owner/operator. No account or multi-user application roles are required.

## 5. Functional requirements

### FR-001 — Storage overview
**Status:** Confirmed.  
The app shall display an overview of the storage locations it can inspect. It shall distinguish the scanned/accessible total from the device's overall storage capacity when those differ.  
**Acceptance:** On launch, the user can identify the available storage source, scan state, scan timestamp if applicable, and whether the result is partial.

### FR-002 — Folder-size listing
**Status:** Confirmed.  
The app shall list directories with calculated sizes, sorted by size descending by default.  
**Acceptance:** For a completed scan, each listed directory shows a human-readable size. Sorting is descending by default and ties are deterministic.

### FR-003 — Proportional usage indicator
**Status:** Confirmed by screenshot.  
The app shall display a proportional visual indicator for each directory relative to the selected parent or scanned scope.  
**Acceptance:** A directory consuming approximately half of the parent's measured bytes receives approximately half of the bar's proportional length, subject to minimum visual affordances. The UI shall not imply proportions based on inaccessible data.

### FR-004 — Directory navigation
**Status:** Confirmed by screenshot.  
The app shall allow navigation into a directory and display its child directories and files, along with the current path.  
**Acceptance:** Opening a directory changes the breadcrumb/current path and shows its accessible immediate children. Back navigation returns to the parent.

### FR-005 — Item counts
**Status:** Confirmed by screenshot.  
The app shall display counts of files and directories, or a clearly labelled combined item count.  
**Acceptance:** Counts reflect successfully enumerated entries only; inaccessible/failed entries are not silently counted as zero.

### FR-006 — Scan and refresh
**Status:** Confirmed by screenshot and description.  
The app shall allow the user to start or refresh a scan and display progress.  
**Acceptance:** The user can start, cancel, and observe scan progress. A failed or cancelled scan does not replace a previously completed snapshot with misleading partial data.

### FR-007 — Least-privilege operation
**Status:** Confirmed.  
The app shall provide useful functionality without root and without requesting broad storage access on first launch.  
**Acceptance:** Fresh installation does not immediately trigger a broad-storage permission prompt. The app explains the coverage available in the current mode.

### FR-008 — User-selected directory access
**Status:** Recommended implementation of confirmed minimal-permission objective.  
The app should use the Storage Access Framework to let users grant access to selected directories. It shall persist grants when supported and allow users to revoke/remove a selected location from the app's scan scope.  
**Acceptance:** A selected tree can be scanned after grant; revoked or invalid grants produce a clear recoverable state.

### FR-009 — Optional broad shared-storage access
**Status:** Conditional assumption/recommendation.  
If broad recursive shared-storage analysis is a core feature and the distribution policy permits it, the app may explain and offer Android All files access (`MANAGE_EXTERNAL_STORAGE`) as an optional capability.  
**Acceptance:** The app explains why the access is needed, what it exposes, how to enable it in system settings, and how the app behaves without it. It checks actual access state on return. It does not repeatedly nag users who decline. The app must not claim Google Play approval is guaranteed.

### FR-010 — Storage coverage and limitations
**Status:** Recommended.  
The app shall communicate the scan scope and identify partial results, skipped directories, and errors.  
**Acceptance:** A result that omits inaccessible content is labelled partial or scoped; the UI provides an explanation or error summary.

### FR-011 — File inspection
**Status:** Assumption.  
The app shall show accessible files within the current directory, including name, size, and type where reliably determined.  
**Acceptance:** File metadata is displayed without opening or uploading file contents.

### FR-012 — File selection for deletion
**Status:** Confirmed.  
The app shall allow the user to select one or more accessible files for deletion.  
**Acceptance:** Only explicitly selected files are included in the review screen/dialog. The user sees item count and estimated total size before confirming.

### FR-013 — Safe deletion
**Status:** Confirmed with platform constraints.  
The app shall delete only files for which it has valid platform authorization, using SAF document operations, MediaStore user-consent APIs, or authorized filesystem operations as appropriate.  
**Acceptance:** Deletion follows the correct API for the source and Android version. Denial or failure is reported; the app does not claim success without confirmation from the operation.

### FR-014 — Post-deletion refresh
**Status:** Recommended.  
After successful deletion, the app shall update affected entries and totals or mark the snapshot stale and offer a rescan.  
**Acceptance:** Deleted entries no longer appear as present in the refreshed view; failed deletions remain visible with an explanation.

### FR-015 — Multiple storage volumes
**Status:** Assumption.  
The app should identify and allow selection of accessible primary and removable storage volumes where supported.  
**Acceptance:** Volumes are identified separately; unavailable/ejected volumes do not crash the app.

### FR-016 — Local persistence
**Status:** Assumption.  
The app should persist scan metadata and the last successful snapshot locally.  
**Acceptance:** The last snapshot can be displayed after process restart with a visible scan timestamp and stale/current status. No file contents are persisted.

### FR-017 — Search and sorting
**Status:** Recommendation.  
The app should support sorting by size/name and filtering the current listing by name.  
**Acceptance:** Sorting and filtering affect the current visible listing without triggering an unnecessary full rescan.

### FR-018 — Treemap visualization
**Status:** Recommended from WinDirStat inspiration.  
The app should provide a treemap view where rectangle area represents file or directory size within the selected scope.  
**Acceptance:** Rectangle areas are proportional to measured bytes; labels are omitted or adapted when space is insufficient; selecting a rectangle opens or selects the represented item. Inaccessible bytes are excluded and the scope is disclosed.

### FR-019 — Scan cancellation and resilience
**Status:** Recommendation.  
The scan shall be cancellable and continue past recoverable per-entry failures.  
**Acceptance:** Cancellation stops further enumeration promptly, preserves the last completed snapshot, and leaves a clear cancelled status. Recoverable failures are counted and summarized.

### FR-020 — Permission/access management
**Status:** Confirmed intent.  
The app shall explain access requirements before launching system permission/settings flows and provide a way to review current access mode.  
**Acceptance:** Users can understand the benefit and limitation of each access mode; denied access does not cause a crash or an infinite prompt loop.

## 6. Non-functional requirements

### NFR-001 — No root dependency
The application shall operate without root. No feature in the initial release may require root to function.

### NFR-002 — Permission minimization
The app shall request only permissions required for a feature, at the time the user invokes that feature. Do not request media permissions merely to gain general folder traversal if SAF or another narrower API is more appropriate.

### NFR-003 — Scan performance
Scanning shall run off the main thread. UI interactions must remain responsive during scans. The app shall report progress and support cancellation. No universal scan-time guarantee is specified because performance depends on storage size, provider speed, and device hardware.

### NFR-004 — Memory efficiency
The scanner shall avoid retaining every file object and UI node in memory for very large trees. Use streaming traversal, bounded batches, and/or database-backed results. Treemap rendering shall have a defined strategy for large item counts.

### NFR-005 — Accuracy and transparency
Sizes and counts shall be derived from accessible metadata. The app shall not silently equate unknown, inaccessible, or failed entries with zero bytes.

### NFR-006 — Reliability
A scan failure shall not corrupt the last known successful snapshot. A single unreadable item shall not terminate the entire scan unless the underlying provider becomes unusable.

### NFR-007 — Privacy
The initial release shall process data locally. File names and directory paths are sensitive metadata; do not transmit them. Do not inspect file contents unless a separately specified feature requires it.

### NFR-008 — Accessibility
Interactive controls shall have meaningful labels, adequate touch targets, readable contrast, and support system font scaling. Treemap entries must have an accessible list-based alternative.

### NFR-009 — Compatibility
Support the selected minimum Android version and test at least one modern Android version plus the minimum supported version. Exact API levels must be validated against current SDK tooling.

### NFR-010 — Maintainability
Separate UI, scan orchestration, storage-provider adapters, persistence, and deletion logic. Platform-specific access decisions must not be duplicated throughout UI code.

## 7. Security and privacy requirements

- **SEC-001:** No root escalation, exploit, hidden API, or bypass of Android storage restrictions.
- **SEC-002:** Do not request `MANAGE_EXTERNAL_STORAGE` at first launch. It must be optional, justified, and invoked only after explicit user intent.
- **SEC-003:** If distributed through Google Play, comply with current All files access eligibility, declaration, and review requirements. Do not assume that describing the app as a storage analyzer guarantees approval.
- **SEC-004:** Never delete without explicit user confirmation.
- **SEC-005:** Deletion must be limited to selected items and authorized locations. Do not recursively delete a folder as a side effect of selecting a file.
- **SEC-006:** Do not transmit paths, file names, sizes, or file contents to a server.
- **SEC-007:** Exclude secrets and local machine configuration from version control.
- **SEC-008:** Validate persisted URI grants and filesystem paths; treat provider responses and file metadata as untrusted.
- **SEC-009:** Avoid logging full user paths or file names in production logs. Diagnostic logging must be minimal and user-controlled.
- **SEC-010:** Handle storage removal, permission revocation, and provider errors safely.

## 8. Inputs and outputs

### Inputs
- User scan request, selected storage volume, selected SAF directory trees, scan options.
- Platform access state and provider metadata.
- User file selection and deletion confirmation.

### Outputs
- Directory/file hierarchy with byte sizes.
- Per-folder item counts.
- Usage bars and treemap rectangles.
- Scan progress, coverage state, warnings, and error summaries.
- Deletion outcome and updated/stale scan state.

## 9. Business rules and calculation semantics

- Store sizes internally as integer bytes (`Long`); format only at presentation time.
- Directory size is the sum of successfully measured descendant file sizes within the scanned scope.
- Do not add child directory totals again when aggregating a parent; avoid double counting.
- A file is counted once in its containing directory.
- Report both file count and directory count internally; a combined item count may be displayed if clearly labelled.
- Unknown size is distinct from zero bytes.
- A directory containing inaccessible descendants must be marked incomplete; its measured total is a lower bound, not a guaranteed complete total.
- Hard links, provider aliases, duplicate content, sparse files, and filesystem allocation size may not be represented consistently by Android APIs. The first release reports logical file lengths where available, not physical disk blocks.
- Free-space/capacity values from platform APIs are separate from the sum of scanned file sizes.

## 10. Error handling

The app shall handle:
- User denies or revokes access.
- Selected document tree becomes unavailable.
- Volume is removed.
- A file disappears during scanning.
- Permission changes while app is backgrounded.
- Provider throws an I/O or security exception.
- Scan is cancelled.
- Deletion is denied or partially fails.
- Database migration or persistence failure.

Errors should be actionable and concise. Do not expose stack traces in the UI.

## 11. Acceptance test overview

| ID | Verification |
|---|---|
| AT-001 | Fresh install starts without broad-access prompt. |
| AT-002 | User can scan an explicitly selected SAF directory tree. |
| AT-003 | Folder list shows correct sizes and proportional bars for a controlled fixture tree. |
| AT-004 | Directory navigation and breadcrumb/back behavior work. |
| AT-005 | File and folder counts match accessible fixture entries. |
| AT-006 | Scan progress, cancellation, and partial failure states are visible. |
| AT-007 | Broad access, if implemented, is opt-in and accurately reports its state. |
| AT-008 | File deletion requires confirmation and uses the appropriate Android API. |
| AT-009 | Denied deletion does not falsely update the result as deleted. |
| AT-010 | Cached results survive restart and show their timestamp/staleness. |
| AT-011 | Large fixture trees do not freeze the UI or cause unbounded memory growth. |
| AT-012 | No file paths or content are transmitted externally. |
| AT-013 | Treemap area and list proportions match the same measured byte totals. |
| AT-014 | Revoked access, unavailable volume, and provider exceptions are handled without crash. |

## 12. Open decisions (resolved)

1. Minimum Android version: `minSdk` 26; the app needs All files access, so Android 11+ works and Android 8-10 show an unsupported message.
2. Distribution channel: Google Play (internal testing first) plus the signed APK in `dist/` for direct install. Target API 36 is required by Play.
3. All files access: required, not optional (product-owner decision, ADR-012/ADR-013). Play policy approval is still pending and not assumed.
4. Removable SD cards: listed in the volume selector together with USB; no physical card was available for testing.
5. Treemap: alternate view; the ranked folder list is the default and the accessible alternative.
