package com.ni6hant.storage_analyzer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ni6hant.storage_analyzer.core.format.SizeFormatter
import com.ni6hant.storage_analyzer.ui.MainViewModel
import com.ni6hant.storage_analyzer.ui.UiState

@Composable
fun IssuesDialog(state: UiState, vm: MainViewModel) {
    val browser = state.browser
    if (!browser.showIssues) return
    AlertDialog(
        onDismissRequest = { vm.setIssuesDialogVisible(false) },
        title = { Text("Scan issues (${browser.session?.issueCount ?: browser.issues.size})") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "These items could not be read or measured. Folders that contain them are marked partial. Their totals are lower bounds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (browser.issues.isEmpty()) {
                    Text("No issue details are stored for this scan.", style = MaterialTheme.typography.bodySmall)
                }
                browser.issues.forEach { issue ->
                    Text("• ${issue.message}", style = MaterialTheme.typography.bodySmall)
                }
                if ((browser.session?.issueCount ?: 0) > browser.issues.size) {
                    Text(
                        "Only the first ${browser.issues.size} issues are shown.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.setIssuesDialogVisible(false) }) { Text("Close") }
        }
    )
}

@Composable
fun DeleteReviewDialog(state: UiState, vm: MainViewModel) {
    val review = state.delete.review ?: return
    val accepted = review.accepted
    AlertDialog(
        onDismissRequest = { if (!state.delete.deleting) vm.closeDeletionReview() },
        title = { Text(if (accepted.isEmpty()) "Nothing can be deleted" else "Delete selected files?") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (accepted.isNotEmpty()) {
                    Text(
                        "Only these selected files will be deleted. Folders are not deleted. Deletion cannot be undone by this app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    accepted.forEach { target ->
                        Row {
                            Text(target.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text(
                                if (target.sizeBytes == null) "Unknown" else SizeFormatter.format(target.sizeBytes),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    HorizontalDivider(Modifier.height(8.dp))
                    Text(vm.deleteSummaryForReview(review), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
                if (review.rejected.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Not included:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                    review.rejected.forEach { outcome ->
                        Text(
                            "${outcome.target.name}: ${outcome.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (state.delete.deleting) {
                    Spacer(Modifier.height(8.dp))
                    Text("Deleting...", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (accepted.isNotEmpty()) {
                Button(
                    onClick = { vm.confirmDeletion() },
                    enabled = !state.delete.deleting
                ) {
                    Text("Delete ${accepted.size} file(s)")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.closeDeletionReview() }, enabled = !state.delete.deleting) {
                Text(if (accepted.isEmpty()) "Close" else "Cancel")
            }
        }
    )
}

@Composable
fun DeletionResultDialog(state: UiState, vm: MainViewModel) {
    val summary = state.delete.result ?: return
    val deleted = summary.deleted
    val notDeleted = summary.notDeleted
    AlertDialog(
        onDismissRequest = { vm.closeDeletionResult() },
        title = { Text("Deletion result") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "Deleted ${deleted.size} of ${summary.outcomes.size} file(s) (${SizeFormatter.format(summary.deletedBytes)}).",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (notDeleted.isNotEmpty()) {
                    Text("Not deleted:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                    notDeleted.forEach { outcome ->
                        Text(
                            "${outcome.target.name}: ${outcome.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (deleted.isNotEmpty()) {
                    Text(
                        "The scan result is marked stale. Rescan to confirm totals and counts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (deleted.isNotEmpty()) {
                    TextButton(onClick = { vm.rescanCurrentLocation() }) { Text("Rescan") }
                }
                Button(onClick = { vm.closeDeletionResult() }) { Text("OK") }
            }
        }
    )
}

@Composable
fun MediaExplanationDialog(state: UiState, vm: MainViewModel) {
    if (!state.showMediaExplanation) return
    AlertDialog(
        onDismissRequest = { vm.dismissMediaExplanation() },
        title = { Text("Scan indexed media") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Benefit: Storage Analyzer can read images, video and audio from Android's media index and show their sizes and folders.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Next, Android asks for media read permission. The app never asks for it at launch. If you decline, folder access still works.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Limit: this is not a full folder scan. Other files, hidden files and some folders are not included. Deletion of indexed media needs your approval in a system dialog on Android 11 and newer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { vm.confirmMediaExplanation() }) { Text("Continue") }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissMediaExplanation() }) { Text("Cancel") }
        }
    )
}

@Composable
fun AllFilesExplanationDialog(state: UiState, vm: MainViewModel) {
    if (!state.showAllFilesExplanation) return
    AlertDialog(
        onDismissRequest = { vm.dismissAllFilesExplanation() },
        title = { Text("All files access") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Why: it is needed for full storage analysis. It lets the app scan whole shared-storage volumes by folder, instead of one selected folder at a time.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "What it exposes: broad read access to shared storage and the ability to delete files you explicitly select. It is not root access. Protected system, app-private and some OEM folders can still be inaccessible.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "How to enable: Android opens a Settings screen next. Turn on \"Allow access to manage all files\" for Storage Analyzer, then return to the app. The app checks the real state when you return.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Without it: folder access (SAF) and indexed media still work.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Google Play restricts this permission to eligible apps and needs a declaration and review. Approval is not guaranteed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { vm.confirmAllFilesExplanation() }) { Text("Open system settings") }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissAllFilesExplanation() }) { Text("Not now") }
        }
    )
}
