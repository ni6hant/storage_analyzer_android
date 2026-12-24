package com.ni6hant.storage_analyzer.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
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
import com.ni6hant.storage_analyzer.core.format.SizeFormatter
import com.ni6hant.storage_analyzer.domain.treemap.ExtensionBreakdown
import com.ni6hant.storage_analyzer.domain.treemap.ExtensionTotal
import com.ni6hant.storage_analyzer.domain.treemap.TreemapItem
import com.ni6hant.storage_analyzer.domain.treemap.TreemapLayout
import com.ni6hant.storage_analyzer.ui.TreemapUiState

/** Vibrant, distinct tile colors. Group colors follow the size order. */
private val extensionColors = listOf(
    Color(0xFFE53935), // red
    Color(0xFF1E88E5), // blue
    Color(0xFF43A047), // green
    Color(0xFFFB8C00), // orange
    Color(0xFF8E24AA), // purple
    Color(0xFF00ACC1), // cyan
    Color(0xFFD81B60), // pink
    Color(0xFF3949AB), // indigo
    Color(0xFF7CB342), // light green
    Color(0xFFF4511E), // deep orange
    Color(0xFF00897B), // teal
    Color(0xFF5E35B1), // deep purple
    Color(0xFF039BE5), // light blue
    Color(0xFFC0CA33), // lime
    Color(0xFFFFB300), // amber
    Color(0xFF6D4C41), // brown
    Color(0xFF546E7A), // blue grey
    Color(0xFF9E9D24), // olive
    Color(0xFFAD1457), // dark pink
    Color(0xFF00838F)  // dark cyan
)
private val otherColor = Color(0xFF9E9E9E)

private fun colorFor(group: ExtensionTotal, index: Int): Color =
    if (group.extension == ExtensionBreakdown.OTHER) otherColor
    else extensionColors[index % extensionColors.size]

/**
 * WinDirStat-style treemap (FR-018, AT-013). Each rectangle is one file
 * extension group for all files under the current folder. Rectangle area is
 * the total measured bytes of that extension; groups run from largest to
 * smallest. The data is grouped only when this view is shown. Tapping does
 * nothing: use the list view to open folders and select files.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
fun TreemapView(
    treemap: TreemapUiState,
    modifier: Modifier = Modifier
) {
    val groups = treemap.groups
    val layoutItems = remember(groups) {
        groups.mapIndexed { index, group -> TreemapItem("ext-$index", group.bytes) }
    }
    val groupById = remember(groups) {
        groups.mapIndexed { index, group -> "ext-$index" to group }.toMap()
    }
    val colorById = remember(groups) {
        groups.mapIndexed { index, group -> "ext-$index" to colorFor(group, index) }.toMap()
    }
    val textMeasurer = rememberTextMeasurer()

    Column(modifier = modifier) {
        when {
            treemap.loading -> Row(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    "Grouping files by extension...",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            groups.isEmpty() -> Text(
                "No files with a known size under this folder. Files with zero or unknown size have no area.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp)
            )
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .semantics {
                            contentDescription = "Treemap of ${groups.size} file extension groups. " +
                                "Rectangle area shows total size per extension, largest first. " +
                                "Use the list view for accessible navigation."
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val rects = TreemapLayout.layout(layoutItems, size.width, size.height)
                        rects.forEach { rect ->
                            val group = groupById[rect.id] ?: return@forEach
                            val color = colorById[rect.id] ?: otherColor
                            val topLeft = Offset(rect.left, rect.top)
                            val rectSize = Size(
                                rect.width.coerceAtLeast(0f),
                                rect.height.coerceAtLeast(0f)
                            )
                            drawRect(color = color, topLeft = topLeft, size = rectSize)
                            drawRect(
                                color = Color.White.copy(alpha = 0.7f),
                                topLeft = topLeft,
                                size = rectSize,
                                style = Stroke(width = 1.5f)
                            )
                            val textColor = if (color.luminance() > 0.55f) Color.Black else Color.White
                            val maxWidth = (rect.width - 8f).toInt().coerceAtLeast(0)
                            val maxHeight = (rect.height - 6f).toInt().coerceAtLeast(0)
                            if (maxWidth > 0 && maxHeight > 0 && rect.width >= 48f && rect.height >= 28f) {
                                val title = textMeasurer.measure(
                                    text = group.label,
                                    style = TextStyle(
                                        color = textColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    overflow = TextOverflow.Ellipsis,
                                    maxLines = 1,
                                    constraints = Constraints(maxWidth = maxWidth, maxHeight = maxHeight)
                                )
                                drawText(title, topLeft = Offset(rect.left + 4f, rect.top + 3f))
                                if (rect.height >= 56f) {
                                    val subtitle = textMeasurer.measure(
                                        text = SizeFormatter.format(group.bytes),
                                        style = TextStyle(color = textColor, fontSize = 10.sp),
                                        overflow = TextOverflow.Ellipsis,
                                        maxLines = 1,
                                        constraints = Constraints(maxWidth = maxWidth, maxHeight = maxHeight)
                                    )
                                    drawText(
                                        subtitle,
                                        topLeft = Offset(rect.left + 4f, rect.top + 3f + title.size.height + 2f)
                                    )
                                }
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    groups.forEachIndexed { index, group ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(12.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(colorFor(group, index))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                group.label,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${group.fileCount} file(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                SizeFormatter.format(group.bytes),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Text(
                        "Rectangle area = total size of files by extension under this folder, largest first. " +
                            "Files with zero or unknown size are not drawn. Use the list view to open folders and select files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }
}
