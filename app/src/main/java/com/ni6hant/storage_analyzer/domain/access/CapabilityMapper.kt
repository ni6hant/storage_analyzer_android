package com.ni6hant.storage_analyzer.domain.access

import com.ni6hant.storage_analyzer.core.model.AccessCapability
import com.ni6hant.storage_analyzer.core.model.SourceType

/** Raw platform facts used to derive access capabilities (SEC-008, FR-020). */
data class PlatformAccessState(
    val sdkInt: Int,
    val safRead: Boolean,
    val safWrite: Boolean,
    val mediaRead: Boolean,
    val allFiles: Boolean
)

/** Central, pure capability mapping. UI never guesses access from stale flags. */
object CapabilityMapper {
    fun map(sourceType: SourceType, state: PlatformAccessState): AccessCapability = when (sourceType) {
        SourceType.SAF -> AccessCapability(
            sourceType = SourceType.SAF,
            granted = state.safRead,
            readable = state.safRead,
            deletable = state.safRead && state.safWrite,
            summary = if (state.safRead) {
                if (state.safWrite) "Folder access granted (read and delete)" else "Folder access granted (read only)"
            } else {
                "No folder grant"
            },
            limitation = "Only the folder you select and its contents are visible. Protected system folders cannot be selected."
        )

        SourceType.MEDIA_STORE -> {
            val supportedDeletion = state.sdkInt >= 30
            AccessCapability(
                sourceType = SourceType.MEDIA_STORE,
                granted = state.mediaRead,
                readable = state.mediaRead,
                deletable = state.mediaRead && supportedDeletion,
                summary = if (state.mediaRead) "Media access granted" else "Media access not granted",
                limitation = if (supportedDeletion) {
                    "Indexed media only (images, video, audio). Other files and folders are not included. Deletion needs your approval in a system dialog."
                } else {
                    "Indexed media only (images, video, audio). Deletion of indexed media is offered on Android 11 and newer only."
                }
            )
        }

        SourceType.ALL_FILES -> {
            val supported = state.sdkInt >= 30
            val granted = supported && state.allFiles
            AccessCapability(
                sourceType = SourceType.ALL_FILES,
                granted = granted,
                readable = granted,
                deletable = granted,
                summary = when {
                    !supported -> "Not available on this Android version"
                    granted -> "All files access granted"
                    else -> "All files access not granted"
                },
                limitation = if (!supported) {
                    "All files access needs Android 11 or newer. Folder access and indexed media still work."
                } else {
                    "Shared storage where Android allows it. Protected system and app folders can stay inaccessible. Google Play may not approve this permission."
                }
            )
        }
    }

    /** SAF deletion requires a read and write grant for the exact tree URI. */
    fun safCapabilityForTree(readGranted: Boolean, writeGranted: Boolean, sdkInt: Int): AccessCapability =
        map(SourceType.SAF, PlatformAccessState(sdkInt = sdkInt, safRead = readGranted, safWrite = writeGranted, mediaRead = false, allFiles = false))
}
