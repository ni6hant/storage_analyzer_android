package com.ni6hant.storage_analyzer.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import com.ni6hant.storage_analyzer.domain.treemap.TreemapItem
import com.ni6hant.storage_analyzer.domain.treemap.TreemapLayout

private val directoryColors = listOf(
    Color(0xFF2E7D32), Color(0xFF388E3C), Color(0xFF43A047),
    Color(0xFF4CAF50), Color(0xFF66BB6A), Color(0xFF81C784)
)
private val fileColors = listOf(
    Color(0xFF1565C0), Color(0xFF1E88E5), Color(0xFF42A5F5),
    Color(0xFF5C6BC0), Color(0xFF78909C)
)

/**
 * WinDirStat-style treemap (FR-018, AT-013). It uses the same measured byte
 * totals as the list. A tap on a folder opens it; a tap on a file toggles its
 * selection. A tap never deletes anything. The list view is the accessible
 * alternative.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
fun TreemapView(
    children: List<StorageEntry>,
    selectedIds: Set<String>,
    onOpenDirectory: (StorageEntry) -> Unit,
    onToggleFile: (StorageEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val positive = remember(children) { children.filter { it.knownSize > 0L } }
    val byId = remember(children) { children.associateBy { it.id } }
    val zeroCount = children.count { it.knownSize <= 0L }
    val layoutItems = remember(positive) { positive.map { TreemapItem(it.id, it.knownSize) } }
    val textMeasurer = rememberTextMeasurer()

    Column(modifier = modifier) {
        if (positive.isEmpty()) {
            Text(
                "No measured bytes to draw in this folder. Unknown or zero sizes have no area.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .semantics {
                        contentDescription = "Treemap of ${positive.size} items. Rectangle area shows measured size. Use the list view for accessible navigation."
                    }
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(layoutItems, selectedIds) {
                            detectTapGestures { offset ->
                                val rects = TreemapLayout.layout(layoutItems, size.width.toFloat(), size.height.toFloat())
                                val hit = rects.firstOrNull { it.contains(offset.x, offset.y) } ?: return@detectTapGestures
                                val entry = byId[hit.id] ?: return@detectTapGestures
                                if (entry.isDirectory) onOpenDirectory(entry) else onToggleFile(entry)
                            }
                        }
                ) {
                    val rects = TreemapLayout.layout(layoutItems, size.width, size.height)
                    rects.forEachIndexed { index, rect ->
                        val entry = byId[rect.id] ?: return@forEachIndexed
                        val selected = entry.id in selectedIds
                        val color = if (entry.isDirectory) {
                            directoryColors[index % directoryColors.size]
                        } else {
                            fileColors[index % fileColors.size]
                        }
                        drawRect(
                            color = color,
                            topLeft = Offset(rect.left, rect.top),
                            size = Size(rect.width.coerceAtLeast(0f), rect.height.coerceAtLeast(0f))
                        )
                        drawRect(
                            color = if (selected) Color.Black else Color.White.copy(alpha = 0.65f),
                            topLeft = Offset(rect.left, rect.top),
                            size = Size(rect.width.coerceAtLeast(0f), rect.height.coerceAtLeast(0f)),
                            style = Stroke(width = if (selected) 4f else 1.5f)
                        )
                        if (rect.width >= 64f && rect.height >= 34f) {
                            val measured = textMeasurer.measure(
                                text = entry.name,
                                style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                overflow = TextOverflow.Ellipsis,
                                maxLines = 1,
                                constraints = Constraints(
                                    maxWidth = (rect.width - 8f).toInt().coerceAtLeast(0),
                                    maxHeight = (rect.height - 6f).toInt().coerceAtLeast(0)
                                )
                            )
                            drawText(measured, topLeft = Offset(rect.left + 4f, rect.top + 3f))
                        }
                    }
                }
            }
            Text(
                "Rectangle area = measured size in this folder. Tap a folder to open it. Tap a file to select it, then use Review deletion. Selected files have a black border." +
                    if (zeroCount > 0) " $zeroCount zero-size item(s) are not drawn." else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}
