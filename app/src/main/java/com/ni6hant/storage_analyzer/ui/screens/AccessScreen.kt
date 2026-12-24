package com.ni6hant.storage_analyzer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ni6hant.storage_analyzer.ui.MainViewModel
import com.ni6hant.storage_analyzer.ui.UiState

@Composable
fun AccessScreen(state: UiState, vm: MainViewModel, onPickFolder: () -> Unit) {
    val access = state.access
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.closeAccess() }) { Text("Back") }
            Text("Access and coverage", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Text(
            "Storage Analyzer starts with the least access it needs. No broad permission is requested at launch. You choose each access mode below.",
            style = MaterialTheme.typography.bodyMedium
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("1. Folder access (SAF, no storage permission)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Benefit: scan any folder you pick, with sizes, counts, a treemap and file deletion when the provider allows it.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "Limit: only selected folders are visible. Protected system folders cannot be selected. Folder grants can be removed here or revoked by the system.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onPickFolder) { Text("Add folder") }
                if (access.trees.isEmpty()) {
                    Text("No folder grants saved.", style = MaterialTheme.typography.bodySmall)
                } else {
                    access.trees.forEach { tree ->
                        Column {
                            Text(tree.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                if (tree.readable) {
                                    if (tree.deletable) "Read and delete access" else "Read-only access"
                                } else {
                                    "Access revoked or unavailable"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (tree.readable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                            )
                            Row {
                                Button(onClick = { vm.startSafScan(tree) }, enabled = tree.readable && !state.scan.running) {
                                    Text("Scan")
                                }
                                TextButton(onClick = { vm.removeSafTree(tree.uri) }) { Text("Remove grant") }
                            }
                        }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("2. Indexed media (MediaStore)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Benefit: fast scan of indexed images, video and audio with their folders.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "Limit: not a full folder scan. Non-media files, hidden files and some folders are not included. Android asks for media read permission only when you start this mode. The permission is " +
                        if (access.sdkInt >= 33) "photos, video and audio read access." else "storage read access.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val media = access.media
                Text(
                    if (media.anyGranted) {
                        if (media.allGranted) "Current state: granted" else "Current state: partially granted (${media.granted.size} of ${media.permissions.size})"
                    } else {
                        "Current state: not granted"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "Deletion: on Android 11 and newer, each deletion needs your approval in a system dialog. On Android 8 to 10, indexed media deletion is not offered.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = { vm.onMediaScanClicked() }, enabled = !state.scan.running) {
                    Text(if (media.anyGranted) "Scan indexed media" else "Grant media access and scan")
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("3. All files access (special system access)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Benefit: full storage analysis. Scan whole shared-storage volumes and removable volumes by folder.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "What it exposes: broad read and delete access to shared storage. It does not give root access. Android can still protect system, app-private and some OEM folders, so coverage can be partial.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "How to enable: the app asks on first launch and opens Android Settings where you turn on \"Allow access to manage all files\". You can also open it from here at any time. The app checks the real state when you return.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Without it: folder access and indexed media remain available.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Policy note: Google Play restricts this permission to eligible apps and requires a declaration and review. Approval is not guaranteed. If it is declined or not approved, the other modes still work.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val cap = access.allFilesCapability
                Text(
                    "Current state: " + when {
                        access.sdkInt < 30 -> "not available on this Android version"
                        cap?.granted == true -> "granted"
                        else -> "not granted"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                if (access.sdkInt >= 30) {
                    if (cap?.granted == true) {
                        Button(onClick = { vm.openAllFilesSettings() }) { Text("Open system settings") }
                    } else {
                        Button(onClick = { vm.onAllFilesEnableClicked() }) { Text("Set up all files access") }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Privacy", style = MaterialTheme.typography.titleMedium)
                Text(
                    "The app has no network permission. File names, folder paths, sizes and contents never leave your device. Scan data is stored only in the app's local database. Removing a folder grant does not delete your files.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
