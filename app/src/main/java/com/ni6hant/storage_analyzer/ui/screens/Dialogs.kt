package com.ni6hant.storage_analyzer.ui.screens

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.ni6hant.storage_analyzer.core.format.SizeFormatter
import com.ni6hant.storage_analyzer.core.model.ScanStatus
import com.ni6hant.storage_analyzer.ui.MainViewModel
import com.ni6hant.storage_analyzer.ui.UiState

private const val HOLD_TO_DELETE_MS = 2000L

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
                if (browser.currentEntry?.isIncomplete == true) {
                    Text(
                        "Partial: some items in this folder could not be read or measured. The total is a lower bound.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                val session = browser.session
                if (session != null && session.status == ScanStatus.PARTIAL) {
                    Text(
                        "This scan is partial (${session.issueCount} issue(s)).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (session != null) {
                    Text(
                        session.scopeDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (browser.issues.isEmpty()) {
                    Text("No issue details are stored for this scan.", style = MaterialTheme.typography.bodySmall)
                }
                browser.issues.forEachIndexed { index, issue ->
                    if (index > 0) HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("• ${issue.message}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        val path = issue.entryHandle?.takeIf { it.isNotBlank() }
                        Text(
                            if (path != null) "Path: $path" else "Path: not available for this item",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
        title = { Text(if (accepted.isEmpty()) "Nothing can be deleted" else "Delete selected items?") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (accepted.isNotEmpty()) {
                    Text(
                        "Only these selected items will be deleted. A deleted folder includes all files and folders inside it. Deletion cannot be undone by this app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    accepted.forEach { target ->
                        Row {
                            Text(
                                if (target.isDirectory) "${target.name} (folder, with contents)" else target.name,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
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
                HoldToConfirmButton(
                    text = "Hold to delete ${accepted.size} item(s)",
                    enabled = !state.delete.deleting,
                    onConfirm = { vm.confirmDeletion() }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.closeDeletionReview() }, enabled = !state.delete.deleting) {
                Text(if (accepted.isEmpty()) "Close" else "Cancel")
            }
        }
    )
}

/**
 * Safety button for the final delete step: a short tap does nothing. The user
 * must hold it for 2 seconds. A shading fills inside the button while held.
 */
@Composable
private fun HoldToConfirmButton(
    text: String,
    enabled: Boolean,
    onConfirm: () -> Unit
) {
    // Real elapsed time, so the 2 second hold does not depend on the system animation scale.
    var progress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnConfirm by rememberUpdatedState(onConfirm)
    val containerColor = MaterialTheme.colorScheme.primary
    val contentColor = MaterialTheme.colorScheme.onPrimary
    val shadeColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (enabled) containerColor else containerColor.copy(alpha = 0.38f))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        if (!currentEnabled) return@detectTapGestures
                        val job = scope.launch {
                            val startNanos = System.nanoTime()
                            progress = 0f
                            while (isActive) {
                                val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
                                val fraction = (elapsedMs / HOLD_TO_DELETE_MS.toFloat()).coerceIn(0f, 1f)
                                progress = fraction
                                if (fraction >= 1f) {
                                    progress = 0f
                                    currentOnConfirm()
                                    break
                                }
                                withFrameNanos { }
                            }
                        }
                        tryAwaitRelease()
                        job.cancel()
                        progress = 0f
                    }
                )
            }
            .semantics {
                role = Role.Button
                stateDescription = "Hold for 2 seconds to delete"
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .background(shadeColor)
            )
        }
        Text(
            text = text,
            color = contentColor,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
        )
    }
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
                    "Deleted ${deleted.size} of ${summary.outcomes.size} item(s) (${SizeFormatter.format(summary.deletedBytes)}).",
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

