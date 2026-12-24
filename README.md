# Android Storage Analyzer

A privacy-conscious, non-root Android storage analyzer inspired by WinDirStat and SD Maid. It helps users understand where storage is being used, navigate folder hierarchies, inspect file and directory sizes, and delete selected files with clear user consent.

> **Important platform constraint:** Android's scoped-storage model prevents an ordinary app from silently enumerating every shared-storage directory. Storage Analyzer is focused on one core feature: full storage analysis. It uses Android's All files access special app access for that purpose and clearly shows the scope actually scanned.

## Project facts (for contributors and agents)

Read this block first. It answers the common questions without searching the code.

- **Current version:** `versionName` `1.0.2`, `versionCode` `5`. Defined only in `app/build.gradle.kts` in `android.defaultConfig` (around lines 16-17).
- **To bump the version:** change `versionCode` and `versionName` in `app/build.gradle.kts`. Increase `versionCode` for every Play upload. Also rename `PlayStore/listing/release-notes-<versionName>.txt` if the version name changes. `gradle.properties` has unused template keys `bihari.versionCode`/`bihari.versionName`; ignore them.
- **Toolchain:** Kotlin 2.0.21, Compose BOM 2025.05.00 + Material 3, AGP 8.10.1, Gradle 8.11.1 wrapper, `compileSdk`/`targetSdk` 36, `minSdk` 26, Room 2.7.1, KSP 2.0.21-1.0.28, DataStore 1.1.7, JDK 17 bytecode.
- **Build and test:** use `./gradlew` (the system Gradle is not compatible). `./gradlew assembleDebug testDebugUnitTest` for debug + JVM tests. `./gradlew connectedDebugAndroidTest` for device tests (needs a connected device or emulator).
- **Release:** the user builds and signs releases manually with `built_version.bat` and `signing.init.gradle` (both are gitignored). Do not run the signing build, do not touch keystore paths. The script puts signed `Storage_Analyzer-<versionName>.apk`, `Storage_Analyzer-<versionName>.aab` and `Storage_Analyzer-<versionName>-mapping.txt` in `dist/` (also gitignored).
- **Git:** local repository only, no remote configured, no push. Make local commits per meaningful change. `icon.png` at the repo root is the untracked source logo.
- **Play Store materials:** the `PlayStore/` folder is gitignored and kept local. It holds store graphics, screenshots, listing text, privacy policy, generator script, and the Play Console answer notes (`PlayStore/play-console-notes.md`).
- **Icons:** launcher icons in `app/src/main/res/mipmap-*/` are PNGs generated from `icon.png`; the adaptive foreground is `ic_launcher_foreground.png` on a white background (`@color/ic_launcher_background`). There is no vector foreground.
- **Tests:** 46 JVM unit tests in 8 classes; 11 instrumentation tests in 3 classes (2 Compose UI, 6 Room repository, 3 provider boundary).
- **Current behavior:** All files access is the only storage permission and the only UI path. See "Implemented behavior" below and ADR-012, ADR-013, ADR-014 in [ARCHITECTURE.md](ARCHITECTURE.md).

## Project objectives

- Show storage usage by directory and file, with readable sizes and item counts.
- Support recursive folder exploration and a visual representation of storage distribution.
- Work without root.
- Ask for All files access on first open, because full storage analysis is the core feature.
- Allow users to delete selected files where Android grants the required access.
- Be honest about inaccessible, excluded, or partially scanned locations.

## Scope

### Initial release

- Request Android's **All files access** special app access on first open and scan shared-storage volumes right away.
- Open the folder tree directly after access is granted (or the last saved tree on later launches).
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

1. Open the app. It opens Android Settings for All files access if it is not granted.
2. Turn on "Allow access to manage all files". When you return, the app scans the primary volume and opens the folder tree.
3. Browse large folders, switch between list and treemap views, and inspect files.
4. Select files, review the exact selection and total size, confirm deletion, and see the result.
5. Rescan or refresh results. Open Settings to choose the theme: Auto, Dark, White, or Black (AMOLED).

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
| Platform storage | `MANAGE_EXTERNAL_STORAGE` (All files access) on Android 11+ |
| Persistence | Room for scan snapshots and metadata; DataStore for preferences |
| Dependency injection | Constructor injection; Hilt only if project complexity justifies it |
| Tests | JUnit, Kotlin test, AndroidX instrumentation, Compose UI tests |
| Build | Gradle Kotlin DSL, Android Gradle Plugin version compatible with installed stable Android Studio |

The implementation agent must verify current stable versions and the repository's installed toolchain before pinning dependencies.

## High-level architecture

```mermaid
flowchart TD
    UI[Compose UI: gate, browser, overview, settings, dialogs] --> VM[MainViewModel / UI state]
    VM --> UC[ScanEngine and DeleteSelectedFilesUseCase]
    UC --> REPO[StorageRepository]
    REPO --> FS[FileSystemStorage: All files access]
    UC --> DB[Room scan snapshots]
    VM --> PREF[DataStore preferences]
```

`SafStorage` and `MediaStoreStorage` stay in the data layer and tests, but no UI or ViewModel path uses them (ADR-013).

## Repository structure

The real package layout is in [ARCHITECTURE.md](ARCHITECTURE.md) section 5. Summary: single `:app` module, package `com.ni6hant.storage_analyzer`, with `core`, `data`, `domain` and `ui` packages. `app/src/test` holds JVM unit tests; `app/src/androidTest` holds instrumentation tests.

## Documentation

- [SRS.md](SRS.md) — testable functional, non-functional, security, and acceptance requirements.
- [ARCHITECTURE.md](ARCHITECTURE.md) — platform constraints, component boundaries, data model, and decisions.
- [IMPLEMENTATION.md](IMPLEMENTATION.md) — dependency-aware implementation milestones.
- [AGENT_PROMPT.md](AGENT_PROMPT.md) — operational master prompt for an agentic coding tool.
- [.agent/STATE.md](.agent/STATE.md) — current persistent implementation checkpoint.
- [TRACEABILITY.md](TRACEABILITY.md) — requirement status and evidence.
- `PlayStore/play-console-notes.md` — local Play Console answers and release checklist (PlayStore is gitignored).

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

- Permission gate: first launch opens Android Settings for All files access (Android 11+). If access is declined, the gate stays with an explanation and a button to open Settings.
- Once access is granted, the app scans the primary storage volume and opens the folder tree at once. Later launches open the last saved tree right away.
- Volume options at the top of the tree (Internal Storage, SD Card, USB, and other mounted volumes). Tapping a volume opens its saved tree or scans it. Mounted volumes update when you return to the app.
- Overview with device capacity, scan status, last scan time and coverage (reached from the tree).
- Settings screen with theme choices: Auto, Dark, White, and Black (AMOLED). The choice is saved in DataStore.
- No Folder Access (SAF) or Indexed Media modes. The app is focused only on full storage analysis.
- Ranked folder/file browser with breadcrumbs, file metadata, filtering, sorting, proportional bars and multi-select for files.
- WinDirStat-style squarified treemap grouped by file extension: all files under the current folder are grouped by extension, largest total first, each extension with its own vibrant color, plus a color legend with size and file count. Folder names/sizes are not drawn in the treemap. The grouping runs in the background only when the Treemap view is shown; tapping does nothing (use the list to open folders and select files). Files with zero or unknown size are not drawn; more than 20 extensions merge the smallest into "Other".
- Explicit delete selection, review dialog with count and total size, guarded filesystem deletion (the UI only reaches the filesystem path), honest per-item results and stale-result marking. SAF and MediaStore delete code remains in the data layer but is unused by the UI.
- Scan issues dialog that shows the exact path of each folder that could not be read.
- Room snapshots that survive restart; cancelled or failed scans never replace the last completed snapshot.
- Unknown sizes remain unknown (not zero), and inaccessible descendants mark ancestor totals as partial lower bounds.

### Technology and build configuration

- Kotlin 2.0.21, Jetpack Compose (BOM 2025.05.00) + Material 3, Coroutines/Flow.
- Android Gradle Plugin 8.10.1, Gradle 8.11.1 wrapper, JDK 17 bytecode.
- `compileSdk`/`targetSdk` 36, `minSdk` 26.
- Room 2.7.1 with KSP 2.0.21-1.0.28; DataStore Preferences 1.1.7.
- No Hilt (constructor injection is enough), no backend, no analytics, no network permission.
- Current version: `versionName` 1.0.2, `versionCode` 5 (`app/build.gradle.kts`).
- Release builds use R8 code shrinking and resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`), with `proguard-android-optimize.txt` and an empty `app/proguard-rules.pro`. Measured sizes: APK 1.56 MB (1,560,364 bytes, was 8.1 MB) and AAB 3.38 MB (3,378,137 bytes, was 7.8 MB); `mapping.txt` is about 26 MB.
- `ndk.debugSymbolLevel = "FULL"` is set, but the only `.so` files are pre-stripped AndroidX libraries, so no native symbol file is produced.
- `built_version.bat` copies `mapping.txt` to `dist/Storage_Analyzer-<versionName>-mapping.txt` for Play deobfuscation.

### Permissions

- On the first launch, the app opens Android Settings for All files access (`MANAGE_EXTERNAL_STORAGE`) on Android 11+. The user turns it on there. The request is recorded and is not repeated on later launches. This is a product-owner override of SEC-002/NFR-002; see ADR-012 and ADR-013 in [ARCHITECTURE.md](ARCHITECTURE.md).
- All files access is required for the app's core feature. Android 8-10 have no All files access; on those versions the app shows an unsupported message.
- The manifest declares only `MANAGE_EXTERNAL_STORAGE` (plus the AndroidX-generated `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`). Unused media read permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`) were removed in version 1.0.1, so Play Console no longer asks for photo/video declarations. The app UI does not use SAF or MediaStore modes.
- Google Play approval for `MANAGE_EXTERNAL_STORAGE` is required for distribution and is not guaranteed. Play requires the Sensitive app permissions → All files access declaration plus a demo video link; see `PlayStore/play-console-notes.md`.

### Verification status

See [TRACEABILITY.md](TRACEABILITY.md) for requirement-by-requirement status and evidence, and [.agent/STATE.md](.agent/STATE.md) for the current checkpoint. 46 JVM unit tests pass. 11 device tests passed on a Xiaomi M2101K6P (Android 16). The R8 release APK was also checked on that device: first launch opened the All files access Settings page, after access the app auto-scanned 46.1 GB (1890 files, 94 folders, 2 issues) and opened the tree, the theme choice survived a force-stop, the saved tree reopened, the issues dialog showed exact paths, the Download folder opened, and logcat had no crash entries. SAF picker flow, MediaStore consent dialog, real deletion on device, removable volumes (SD card/USB) and Android 8-11 were not exercised in this environment.

## Source references

- [Android storage overview](https://developer.android.com/training/data-storage)
- [Storage Access Framework: documents and files](https://developer.android.com/training/data-storage/shared/documents-files)
- [Android storage use cases and best practices](https://developer.android.com/training/data-storage/use-cases)
- [MediaStore API reference](https://developer.android.com/reference/android/provider/MediaStore)
- [Google Play: All files access permission policy](https://support.google.com/googleplay/android-developer/answer/10467955)

## Project status

The initial release (1.0.2, versionCode 5) is implemented and ready for Play Store upload by the owner. The release build uses R8 shrinking. See [TRACEABILITY.md](TRACEABILITY.md) for verified vs. unverified items, [.agent/STATE.md](.agent/STATE.md) for the session checkpoint, and `PlayStore/play-console-notes.md` for the Play Console forms and checklist.
