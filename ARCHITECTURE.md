# Technical Architecture

## 1. Architectural summary

Use a **single native Android application** written in Kotlin. Keep the architecture layered and modular by responsibility, but do not introduce microservices or a separate backend. The product is a local storage utility and has no confirmed network requirement.

Implemented pattern:
- Jetpack Compose UI (single activity, sealed `Screen` state, `BackHandler`).
- `MainViewModel` exposing immutable UI state via `StateFlow`.
- Domain use cases: `ScanEngine` (scan orchestration, aggregation, issues) and `DeleteSelectedFilesUseCase`.
- Storage-provider abstraction (`StorageTreeReader`) with `FileSystemStorage` as the only provider reached by the UI. `SafStorage` and `MediaStoreStorage` remain in the data layer and tests as legacy paths (ADR-013).
- Room for scan snapshots, entries and issues; DataStore for the theme and the first-launch flag.
- Kotlin Coroutines for asynchronous work and cancellation.

Current build identity: `versionName` 1.0.2, `versionCode` 5, `applicationId` `com.ni6hant.storage_analyzer`, `compileSdk`/`targetSdk` 36, `minSdk` 26. Both version fields are in `app/build.gradle.kts` only.

## 2. Technology selection and trade-offs

| Technology | Decision | Rationale / trade-off |
|---|---|---|
| Kotlin | Selected | First-class Android language, platform APIs, null safety, coroutines, mature ecosystem. |
| Java | Not primary | Fully viable, but Kotlin provides more concise modern Android development and coroutine support. |
| Jetpack Compose | Selected | Declarative UI, state-driven lists and custom treemap canvas. Traditional Views remain viable but are not needed for a new app. |
| Rust | Not selected for initial release | Could provide a fast portable traversal/aggregation core, but Android SAF/MediaStore integration remains Kotlin/JVM-facing. JNI/FFI complexity is not justified before profiling. |
| Go | Not selected | Limited benefit for a platform-API-heavy Android-only app; introduces runtime/interop or non-native UI trade-offs. |
| Python | Not selected | Not suitable as the primary production Android app runtime for this native utility. |
| Room | Selected | Structured local persistence for snapshots, scan entries, and metadata. |
| DataStore | Selected | Small preferences and user settings. |
| Hilt | Optional | Use only if dependency graph grows enough to justify it; constructor injection is sufficient for a small app. |
| WorkManager | Conditional | Use for deferrable/resumable background work only if product requirements justify it. A foreground service may be needed for long user-initiated scans with a persistent notification, subject to current Android rules. |

Use current stable compatible dependency versions after environment inspection. Do not blindly copy versions from an old template.

## 3. Android storage access model

The architecture originally defined three access paths. Per ADR-012 and ADR-013 the shipped app uses only path 3.3 (All files access). Sections 3.1 and 3.2 describe the remaining data-layer provider classes and their tests; no UI or ViewModel path calls them. The manifest declares only `MANAGE_EXTERNAL_STORAGE`.

### 3.1 MediaStore
Use MediaStore for indexed media collections and supported metadata queries. It is not a complete general-purpose directory walker. Media permissions and Android Photo Picker requirements vary by API level and use case. Do not request image/video/audio permissions unless the actual feature and current platform rules require them.

### 3.2 Storage Access Framework (SAF)
Use `ACTION_OPEN_DOCUMENT_TREE` (or the current Activity Result contract) for user-selected directory trees. Persist URI permissions when available. Traverse using `DocumentFile` or direct `DocumentsContract` queries where justified and benchmarked.

SAF is privacy-preserving and avoids broad storage permission, but:
- Access is limited to the selected tree and provider behavior.
- Some protected/system directories cannot be selected or traversed.
- Provider enumeration may be slower or less complete than direct filesystem traversal.
- Cloud-backed document providers may represent remote content; the app should clearly scope itself to local device storage or disclose provider origin.

### 3.3 All files access
On Android 11+ broad shared-storage access uses `MANAGE_EXTERNAL_STORAGE` special app access. It is not an ordinary runtime permission. Per the product-owner override recorded in ADR-012, the app:
- Opens the All files access Settings screen on first launch (Android 11+) when access is not granted.
- Records the first-launch request so it is not repeated on later launches.
- Still explains the permission before manual requests from the overview or access screen.
- Rechecks access on resume and when returning from Settings.
- Provides useful limited functionality if declined (SAF folder access and indexed media).
- Keeps this capability isolated behind a provider adapter.

Protected locations, including certain app-private/system-managed areas, may remain inaccessible. Never promise unrestricted access to all device storage.

**Distribution risk:** Google Play restricts this permission to eligible core use cases and requires a declaration/review. The project description is file-manager/storage-analysis adjacent, but approval is not guaranteed. If Play approval is unavailable, ship a SAF/MediaStore-limited mode or choose another distribution route; do not disguise the app's purpose.

## 4. Component architecture

```mermaid
flowchart TB
  subgraph Presentation
    Screen[Compose Screens]
    VM[ViewModels / StateFlow]
  end
  subgraph Domain
    Scan[ScanStorage Use Case]
    Aggregate[Size Aggregator]
    Delete[DeleteSelectedFiles Use Case]
    Access[Access Capability Evaluator]
  end
  subgraph Data
    Repo[StorageRepository]
    SAF[SafStorageProvider]
    Media[MediaStoreProvider]
    Broad[FileSystemProvider]
    DAO[Room DAO]
    Pref[DataStore]
  end
  Screen --> VM
  VM --> Scan
  VM --> Delete
  VM --> Access
  Scan --> Repo
  Scan --> Aggregate
  Delete --> Repo
  Repo --> SAF
  Repo --> Media
  Repo --> Broad
  Scan --> DAO
  VM --> DAO
  Access --> Pref
```

### Responsibilities

- **Compose screens:** render overview, folder list, treemap, breadcrumbs, scan progress, access explanation, file details, and deletion confirmation.
- **ViewModels:** own screen state, user intents, navigation selection, and UI-safe error mapping.
- **Use cases:** coordinate scan lifecycle, aggregation, cancellation, deletion review, and post-operation refresh.
- **StorageRepository:** choose eligible providers based on source and access state; expose normalized entries and capability metadata.
- **SAF provider:** traverse user-granted document trees and delete documents when supported.
- **MediaStore provider:** query indexed media and perform user-mediated media deletion when required.
- **Filesystem provider:** optional direct traversal only when All files access is granted and API/device conditions permit.
- **Room:** persist scan sessions and normalized entries or a compact hierarchy.
- **DataStore:** persist view preferences, selected roots, and onboarding/access explanation state.

## 5. Actual package layout

Single `:app` module, package `com.ni6hant.storage_analyzer`:

```text
app/
  build.gradle.kts                  # versions (versionCode/versionName), SDK levels, R8 + shrink config
  proguard-rules.pro                # empty rules file (comments only)
  src/main/
    AndroidManifest.xml             # only MANAGE_EXTERNAL_STORAGE
    java/com/ni6hant/storage_analyzer/
      core/
        format/    EntrySorter.kt, SizeFormatter.kt
        model/     Models.kt, UiEnums.kt
      data/
        database/  AppDatabase.kt, Daos.kt, Entities.kt, StorageRepository.kt
        preferences/ UserPreferences.kt   # DataStore: theme, first-launch flag
        storage/   AccessManager.kt, AndroidDeletionPort.kt, FileSystemStorage.kt,
                   MediaStoreStorage.kt (legacy), SafStorage.kt (legacy)
      domain/
        access/    CapabilityMapper.kt
        deletion/  DeleteSelectedFilesUseCase.kt
        scan/      ScanEngine.kt
        treemap/   TreemapLayout.kt, ExtensionBreakdown.kt
      ui/          MainActivity.kt, MainViewModel.kt, UiState.kt, Components.kt
        screens/   BrowserScreen.kt, OverviewScreen.kt, SettingsScreen.kt,
                   TreemapView.kt, Dialogs.kt
        theme/     Theme.kt
    res/
      mipmap-*/           ic_launcher.png, ic_launcher_foreground.png (PNG from root icon.png)
      mipmap-anydpi-v26/  ic_launcher.xml (adaptive, white @color/ic_launcher_background)
      values/             colors.xml, strings.xml, themes.xml
  src/test/                          # 7 JVM unit test classes (39 tests)
  src/androidTest/                   # AppUiTest, StorageRepositoryInstrumentedTest, ProvidersInstrumentedTest (11 tests)
```

Root tools: `built_version.bat` and `signing.init.gradle` (gitignored, user-owned release signing); `PlayStore/` (gitignored local store assets and Play Console notes).

## 6. Core domain model

Suggested conceptual models (not mandated class names):

- `StorageLocation`: stable identifier, display name, source type, removable flag, capacity/free-space if available.
- `AccessCapability`: provider type, granted state, root URI/path identifier, readable/deletable capabilities, limitation description.
- `StorageEntry`: stable entry ID, parent ID, display name, kind (file/directory), logical size bytes nullable, child counts, source URI/path handle, metadata timestamp.
- `ScanSession`: ID, location, scope description, started/completed timestamps, status, bytes measured, entries processed, error count, coverage completeness.
- `ScanIssue`: entry reference if available, error category, safe user-facing message.
- `DeletionRequest`: explicit selected entry handles and estimated bytes; never derive deletion target from display name alone.

Persist opaque URIs/handles securely and validate them before operations. Avoid storing raw file contents.

## 7. Scan and aggregation flow

```mermaid
sequenceDiagram
  participant U as User
  participant UI as Compose UI
  participant VM as ViewModel
  participant UC as Scan Use Case
  participant P as Storage Provider
  participant DB as Room
  U->>UI: Start scan
  UI->>VM: Scan intent
  VM->>UC: Start with selected scope
  UC->>P: Enumerate entries (stream/batches)
  loop Entries
    P-->>UC: Entry metadata / recoverable issue
    UC->>DB: Persist batch / update aggregate
    UC-->>VM: Progress state
    VM-->>UI: Render progress
  end
  UC->>DB: Mark snapshot complete or partial
  UC-->>VM: Final scan result
  VM-->>UI: Show result and coverage
```

### Scanning rules
- Perform I/O off the main thread.
- Prefer streaming or bounded batches.
- Support cancellation cooperatively.
- Track visited document IDs/URIs when necessary to avoid provider cycles or duplicate enumeration.
- Handle races where entries disappear during a scan.
- Never follow arbitrary symbolic links if a filesystem provider exposes them without a clear safe policy.
- Aggregate bytes once per file. Parent totals are computed from descendants, not by summing both parent and child directory rows.
- Mark parent totals incomplete when descendants were skipped or failed.
- Persist the last successful snapshot separately from an in-progress scan.
- Define whether the scan is a point-in-time approximation; concurrent file changes can make totals drift.

## 8. Treemap and list rendering

The folder list uses measured bytes to calculate bar proportion:

`proportion = itemBytes / parentMeasuredBytes`

Guard zero/unknown denominators and clamp display values. The treemap uses the same byte model and a deterministic squarified layout algorithm (`TreemapLayout`). Its blocks are **file-extension groups**, not folders: `ExtensionBreakdown.group` sums known bytes per extension (lowercase, no dot; names with no usable extension share "No extension"; >20 extensions merge the smallest into "Other") and sorts largest first. It reads all files under the current folder through `StorageRepository.filesUnder` (walks the session's entries in memory), so it runs off the main thread and only when the Treemap view is shown (`MainViewModel.computeTreemap`). `TreemapView` assigns a vibrant color per group by size order, picks black/white text by luminance, and shows a legend with extension, file count and size. Tiles are not clickable; the list view handles opening folders and selecting files.

For very large trees:
- Render only the current scope or a bounded number of visible nodes.
- Aggregate small entries into an "Other" bucket only if the UI clearly labels that aggregation.
- Provide list navigation as the accessible and precise alternative.
- Do not keep all Compose nodes alive for every scanned file.

## 9. Deletion architecture

Deletion is a separate domain use case and must not be hidden inside scanning.

1. User selects exact entries.
2. App validates that handles still refer to the selected entries and that source capabilities permit deletion.
3. App shows a review of names, count, and estimated bytes.
4. App requests confirmation.
5. Provider executes the correct platform flow:
   - SAF: document provider delete operation, with result handling.
   - MediaStore: use user-consent APIs such as `MediaStore.createDeleteRequest()` on supported Android versions when required.
   - Broad filesystem: perform only when the special access is currently granted and the target is within permitted scope.
6. Report per-item success/failure where possible.
7. Invalidate or update affected scan entries and prompt for rescan.

No permanent-delete operation may be triggered by tapping a treemap rectangle or opening a file.

## 10. Persistence

Room tables may include:
- `scan_session`
- `storage_entry`
- `scan_issue`
- `granted_tree` (URI and grant metadata, with lifecycle validation)

DataStore may include:
- last selected view (list/treemap)
- sort order
- onboarding explanation version
- optional scan preferences

Avoid storing every provider-specific transient object. Use stable normalized identifiers and provider handles.

For large scans, benchmark database batch size and indexing. Consider pruning old snapshots and provide a clear policy; do not silently delete user files as part of cache cleanup.

## 11. Error and capability model

Normalize provider exceptions into domain outcomes such as:
- access denied/revoked
- entry unavailable
- unsupported operation
- volume unavailable
- provider I/O failure
- deletion denied
- cancelled

Capability evaluation must be centralized. UI must not infer permission state from stale cached booleans.

## 12. Security, privacy, and logging

- No network permission unless a separately approved feature requires it.
- Do not add analytics/crash reporting SDKs by default.
- Do not log complete paths or file names in release builds.
- Do not upload directory trees.
- Treat SAF URIs as opaque identifiers; do not assume they map to raw filesystem paths.
- Keep broad permission isolated and auditable.
- Confirm deletion and handle partial outcomes honestly.

## 13. Build, test, and deployment

- Android Studio / Gradle Kotlin DSL.
- Select compile/target SDK based on current stable SDK and policy at implementation time.
- Use Android emulator plus physical-device testing for SAF and removable storage; emulator-only tests cannot fully validate OEM document providers.
- Build debug and release variants.
- Do not sign a release with developer credentials or publish it unless explicitly authorized.

## 14. Architecture decision records

### ADR-001: Native Kotlin rather than cross-platform
**Decision:** Kotlin + Android Jetpack.  
**Reason:** Storage access is deeply coupled to Android framework APIs and permission/version behavior. A cross-platform UI would not remove this complexity and may add plugin/bridge dependencies.

### ADR-002: Least-privilege access first
**Decision:** SAF and MediaStore are baseline paths; All files access is optional.  
**Reason:** User asked to minimize permissions. Android and Google Play require privacy-preserving alternatives to be considered before broad access.

### ADR-003: No backend
**Decision:** Local-only architecture.  
**Reason:** No cloud, account, sync, or remote processing requirement exists. A backend would add cost and expose sensitive metadata without product benefit.

### ADR-004: Keep scanning and deletion separate
**Decision:** Distinct use cases and provider capabilities.  
**Reason:** Read access does not imply delete access; deletion has additional consent and failure semantics.

### ADR-005: Preserve partial-result semantics
**Decision:** Scan records include coverage completeness and issues.  
**Reason:** Android access restrictions make a single unqualified "total storage analyzed" misleading.

## 15. External technical references

- Android data storage overview: https://developer.android.com/training/data-storage
- SAF documents and files: https://developer.android.com/training/data-storage/shared/documents-files
- Storage use cases: https://developer.android.com/training/data-storage/use-cases
- MediaStore reference: https://developer.android.com/reference/android/provider/MediaStore
- Google Play All files access policy: https://support.google.com/googleplay/android-developer/answer/10467955

## 16. Implementation decisions recorded during build

### ADR-006: Single `:app` module, version pins matched to the verified toolchain
- **Decision:** One `:app` module; AGP 8.10.1, Gradle 8.11.1, Kotlin 2.0.21, Compose BOM 2025.05.00, Room 2.7.1, KSP 2.0.21-1.0.28, DataStore 1.1.7.
- **Reason:** These versions were verified compatible and available in the build environment. The copied template references to a second module (`:engine`, `BihariLudo`) were removed from `settings.gradle.kts`; the user's root plugin versions, `gradle.properties` and release scripts were kept.
- **Android levels:** `minSdk` 26, `compileSdk`/`targetSdk` 36 (SDK 36 installed; device under test runs API 36). Google Play requires target API 36 or higher for new releases.

### ADR-007: Scan finalization only on success
- **Decision:** A scan writes entry batches directly to Room, but the session row is inserted only in `finalizeSession`. Cancelled or failed scans call `discardSession`, which removes the session's rows. A partial scan (completed with issues) is saved with status `PARTIAL`. Only the newest snapshot per location is kept, capped at 8 sessions total.
- **Reason:** Guarantees that a failed or cancelled scan cannot overwrite the last completed snapshot (FR-006, NFR-006) without needing an extra transaction around the whole scan.

### ADR-008: MediaStore is exposed as a virtual folder tree
- **Decision:** `MediaStoreStorage` builds a virtual tree from `RELATIVE_PATH` (API 29+) or `DATA` (API 26-28) with handles like `mediastore://dir/DCIM/Camera/` and MediaStore content URIs for files. The root is `"Indexed media"` and the scope text states it is not a full folder scan. Deletion on API 30+ first uses `MediaStore.createDeleteRequest`, launched through `StartIntentSenderForResult`; approval is passed back to the ViewModel before the actual delete.
- **Reason:** Gives a browsable, aggregatable structure through the same `StorageTreeReader` contract without treating MediaStore as a filesystem.

### ADR-009: All files access only on Android 11+
- **Decision:** `FileSystemStorage` is available only when `Build.VERSION.SDK_INT >= 30` and `Environment.isExternalStorageManager()` is true. On Android 8-10 broad mode is not offered; SAF and MediaStore remain.
- **Reason:** Avoids adding legacy `WRITE_EXTERNAL_STORAGE` runtime permissions and keeps the manifest minimal (NFR-002). Documented as a limitation.

### ADR-010: UI navigation without Navigation Compose
- **Decision:** A small sealed `Screen` state in `MainViewModel` with `BackHandler` replaces a navigation graph. One activity-level ViewModel owns app, browser, scan and deletion state.
- **Reason:** Fewer dependencies and a single source of truth for the browser and deletion flows; adequate for three screens.

### ADR-011: Test strategy under an offline-first environment
- **Decision:** Pure JVM unit tests cover formatting, sorting, capability mapping, treemap layout, scan engine with a fake reader/sink, and deletion use case with a fake port. Room repository and provider boundary behavior run as instrumentation tests on the connected device; Compose UI tests cover overview and access screens.
- **Reason:** Domain logic is fully testable without Android; platform integration is verified where a device is available.

### ADR-013: Focus the app on All files access only, auto-open the tree, add theme settings
- **Decision:** Remove Folder Access (SAF) and Indexed Media from the app UI and flow. The app requests All files access on first launch, shows a permission gate if it is not granted, and on Android 8-10 shows an unsupported message. When access is granted, it scans the primary volume and opens the folder tree when the scan finishes; later launches open the last saved tree at once. The Access screen is removed. The top-row Settings button opens a Settings screen with theme options: Auto, Dark, White, Black (AMOLED), saved in DataStore.
- **Reason:** Product owner request: keep the app laser-focused on the core value (storage analysis).
- **Consequences:** SAF and MediaStore provider classes and their tests remain in the data layer for now, but no UI or ViewModel path uses them. `SourceType` keeps its enum values so existing stored sessions and domain tests remain valid. Android 11+ is required for the app to work.

### ADR-012: Request All files access on first launch (product-owner override)
- **Decision:** On the first launch on Android 11+, if All files access is not granted, the app opens `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` right away. A DataStore flag (`first_launch_access_prompted`) records that the request was shown so it does not repeat on later launches. The user still enables the permission in Android Settings. If it is declined, a permission gate with a retry button stays (the SAF/MediaStore fallback was later removed by ADR-013).
- **Reason:** The product owner stated that full storage analysis is the core feature and asked for the system access request on first open. This overrides the original SEC-002/NFR-002/AT-001 rule ("never request at launch").
- **Consequences:** Original requirement text in `SRS.md` and `AGENT_PROMPT.md` is preserved; the deviation is recorded in `TRACEABILITY.md`. Android 8-10 have no All files access and show an unsupported message. `AppUiTest` records the flag before launching so UI tests stay on the overview screen.
- **Later change (ADR-013):** the UI no longer falls back to SAF or indexed media. All files access is required.

### ADR-014: Release build, versioning, Play Store constraints, and icons
- **Decision:** `versionName`/`versionCode` live only in `app/build.gradle.kts` (`android.defaultConfig`). Current release: `versionName` 1.0.2, `versionCode` 5. `compileSdk`/`targetSdk` 36 (Play requires target API 36 for new releases), `minSdk` 26. Release build sets `isMinifyEnabled = true`, `isShrinkResources = true`, `proguard-android-optimize.txt` + empty `app/proguard-rules.pro`, and `ndk.debugSymbolLevel = "FULL"`. The launcher icons are PNGs in `mipmap-*/` generated from the root `icon.png`; the adaptive foreground is `ic_launcher_foreground.png` on white, and the old vector foreground was deleted. `READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO` were removed from the manifest so Play does not request photo/video declarations.
- **Release ownership:** `built_version.bat` and `signing.init.gradle` are gitignored and run only by the owner. `built_version.bat` copies the release APK, AAB and R8 `mapping.txt` into `dist/` as `Storage_Analyzer-<versionName>{.apk,.aab,-mapping.txt}`.
- **Sizes measured:** APK 1.56 MB (1,560,364 bytes, was 8.1 MB); AAB 3.38 MB (3,378,137 bytes, was 7.8 MB); mapping about 26 MB.
- **Play Console notes:** the AAB embeds the R8 mapping (`BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map`); upload the mapping file only if Play still warns. The native debug symbols warning is expected and harmless: the only `.so` files are pre-stripped AndroidX libraries, so `debugSymbolLevel` produces no symbol file. Google Play requires the All files access declaration and a demo video link; answers are in `PlayStore/play-console-notes.md`.
- **Reason:** Play rejected target API 35, needed a bigger versionCode, and the release was too large; R8 shrinking cut the APK about 5×. Removing unused media permissions cleared the Play photo/video declaration error.
