# Android Storage Analyzer

A privacy-conscious, non-root Android storage analyzer inspired by WinDirStat and SD Maid. It helps users understand where storage is being used, navigate folder hierarchies, inspect file and directory sizes, and delete selected files with clear user consent.

> **Important platform constraint:** Android's scoped-storage model prevents an ordinary app from silently enumerating every shared-storage directory. The product must clearly show the scope actually scanned. Broad access, if offered, is optional and requires a separate user decision.

## Project objectives

- Show storage usage by directory and file, with readable sizes and item counts.
- Support recursive folder exploration and a visual representation of storage distribution.
- Work without root.
- Start with the least-privilege access path and explain any additional access before asking.
- Allow users to delete selected files where Android grants the required access.
- Be honest about inaccessible, excluded, or partially scanned locations.

## Scope

### Initial release

- Scan accessible shared-storage locations.
- Offer a no-special-permission experience using Android media indexing and user-selected directories.
- Offer optional broad shared-storage scanning through Android's **All files access** special app access, only after an explanatory disclosure and only if the distribution model permits it.
- Display a folder-size list with proportional usage bars, a hierarchical browser, and a treemap-style visualization.
- Display file counts, folder counts, scan progress, errors, and inaccessible areas.
- Delete selected files using the appropriate Android API and user confirmation flow.
- Persist scan metadata locally so the app can display the last scan while clearly identifying stale results.

### Out of scope for the initial release

- Root access or root-only inspection.
- Silent deletion, bulk destructive actions without confirmation, or bypassing Android restrictions.
- Cloud storage analysis, network shares, duplicate detection, cleanup recommendations, app-private data inspection, or automatic deletion.
- Promising complete analysis of protected Android system/app directories.

## Target users

Android users who want to understand which folders consume local storage and selectively remove files they choose.

## Key workflows

1. Open the app and see available storage volumes and the current scan coverage.
2. Start a scan using the least-privilege sources available.
3. Optionally grant access to a specific directory using the system folder picker.
4. Optionally enable All files access after reading what it enables and why it is requested.
5. Browse large folders, switch between list and treemap views, and inspect files.
6. Select files, review the exact selection and total size, confirm deletion, and see the result.
7. Rescan or refresh results.

## Screenshots supplied as visual references

The supplied screenshots show:
- A root-level storage list with folder names, sizes, item counts, and green proportional usage bars.
- A nested directory view with the current path, item count, total used size, and a scan/refresh affordance.

They are visual inspiration, not a requirement to copy the source app's branding or exact layout.

## Recommended technology stack

| Area | Selection |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3 |
| Architecture | Single Android application, layered MVVM / unidirectional data flow |
| Async work | Kotlin Coroutines and Flow |
| Platform storage | Storage Access Framework (SAF), MediaStore, optional `MANAGE_EXTERNAL_STORAGE` |
| Persistence | Room for scan snapshots and metadata; DataStore for preferences |
| Dependency injection | Constructor injection; Hilt only if project complexity justifies it |
| Tests | JUnit, Kotlin test, AndroidX instrumentation, Compose UI tests |
| Build | Gradle Kotlin DSL, Android Gradle Plugin version compatible with installed stable Android Studio |

The implementation agent must verify current stable versions and the repository's installed toolchain before pinning dependencies.

## High-level architecture

```mermaid
flowchart TD
    UI[Compose UI] --> VM[ViewModels / UI state]
    VM --> UC[Scan and file-operation use cases]
    UC --> REPO[Storage repository]
    REPO --> SAF[SAF tree provider]
    REPO --> MS[MediaStore provider]
    REPO --> FS[Optional broad-access filesystem provider]
    UC --> DB[Room scan snapshots]
    VM --> PREF[DataStore preferences]
```

## Repository structure

The implementation agent should create the Android project structure after inspecting the target environment. A suggested package layout is documented in [ARCHITECTURE.md](ARCHITECTURE.md).

## Documentation

- [SRS.md](SRS.md) — testable functional, non-functional, security, and acceptance requirements.
- [ARCHITECTURE.md](ARCHITECTURE.md) — platform constraints, component boundaries, data model, and decisions.
- [IMPLEMENTATION.md](IMPLEMENTATION.md) — dependency-aware implementation milestones.
- [AGENT_PROMPT.md](AGENT_PROMPT.md) — operational master prompt for an agentic coding tool.
- [.agent/STATE.md](.agent/STATE.md) — initial persistent implementation state.

## Important platform and distribution notes

- SAF lets the user select a directory and grants access to that selected tree; it does not imply unrestricted access to all shared storage.
- MediaStore is appropriate for indexed media access and supported user-approved deletion flows, but it is not a general-purpose recursive filesystem index.
- Android 11+ `MANAGE_EXTERNAL_STORAGE` is special access, not an ordinary runtime permission. Google Play restricts it to eligible core use cases and requires declaration/review. Do not assume approval.
- Android and OEM document providers may differ. Protected locations can remain inaccessible even when broad access is granted.
- File sizes are measured from accessible metadata. Directory totals may be incomplete when child entries cannot be enumerated.

## Getting started

The Android application is implemented in the single `:app` module.

```bash
# Build debug APK and run JVM unit tests
./gradlew assembleDebug testDebugUnitTest

# Run instrumentation and Compose UI tests on a connected device/emulator
./gradlew connectedDebugAndroidTest
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`. Release builds and signing are handled manually by the project owner.

### Implemented behavior

- Overview with device capacity, scan status, last scan time, coverage and access warnings.
- Folder access through SAF with persisted read/write grants, removal and revoked-grant handling.
- Indexed media scan through MediaStore, with media permission requested only after an explanation.
- All files access (Android 11+), requested on first launch by opening Android Settings, and rechecked when returning from Settings. Folder access and indexed media stay available if it is declined.
- Ranked folder/file browser with breadcrumbs, file metadata, filtering, sorting, proportional bars and multi-select for files.
- WinDirStat-style squarified treemap that uses the same measured byte totals as the list, with the list as the accessible alternative.
- Explicit delete selection, review dialog with count and total size, provider-specific deletion (SAF, MediaStore consent on Android 11+, guarded filesystem), honest per-item results and stale-result marking.
- Room snapshots that survive restart; cancelled or failed scans never replace the last completed snapshot.
- Unknown sizes remain unknown (not zero), and inaccessible descendants mark ancestor totals as partial lower bounds.

### Technology and build configuration

- Kotlin 2.0.21, Jetpack Compose (BOM 2025.05.00) + Material 3, Coroutines/Flow.
- Android Gradle Plugin 8.10.1, Gradle 8.11.1 wrapper, JDK 17 bytecode.
- `compileSdk`/`targetSdk` 35, `minSdk` 26.
- Room 2.7.1 with KSP 2.0.21-1.0.28; DataStore Preferences 1.1.7.
- No Hilt (constructor injection is enough), no backend, no analytics, no network permission.

### Permissions

- On the first launch, the app opens Android Settings for All files access (`MANAGE_EXTERNAL_STORAGE`) on Android 11+. The user turns it on there. The request is recorded and is not repeated on later launches. This is a product-owner override of SEC-002/NFR-002; see ADR-012 in [ARCHITECTURE.md](ARCHITECTURE.md).
- SAF folder access needs no storage permission.
- `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO` (and `READ_EXTERNAL_STORAGE` up to API 32) are requested only after the user starts the indexed media flow and reads the explanation.
- `MANAGE_EXTERNAL_STORAGE` is declared for full storage analysis. If it is declined, folder access and indexed media still work. Google Play approval is required for distribution and is not guaranteed.

### Verification status

See [TRACEABILITY.md](TRACEABILITY.md) for requirement-by-requirement status and evidence, and [.agent/STATE.md](.agent/STATE.md) for the current checkpoint. Unit tests (34) and device tests (11 on a Xiaomi M2101K6P, Android 16) passed. SAF picker flow, All files grant flow, MediaStore consent dialog, real deletion on device, removable volumes and Android 8-11 were not exercised in this environment.

## Source references

- [Android storage overview](https://developer.android.com/training/data-storage)
- [Storage Access Framework: documents and files](https://developer.android.com/training/data-storage/shared/documents-files)
- [Android storage use cases and best practices](https://developer.android.com/training/data-storage/use-cases)
- [MediaStore API reference](https://developer.android.com/reference/android/provider/MediaStore)
- [Google Play: All files access permission policy](https://support.google.com/googleplay/android-developer/answer/10467955)

## Project status

The initial release implementation is complete and builds as a debug APK. See [TRACEABILITY.md](TRACEABILITY.md) for verified vs. unverified items and [.agent/STATE.md](.agent/STATE.md) for the session checkpoint.
