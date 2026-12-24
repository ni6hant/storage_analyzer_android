package com.ni6hant.storage_analyzer

import com.ni6hant.storage_analyzer.domain.treemap.TreemapItem
import com.ni6hant.storage_analyzer.domain.treemap.TreemapLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** FR-018, AT-013: treemap area is proportional to measured bytes. */
class TreemapLayoutTest {

    @Test
    fun areasAreProportionalToWeights() {
        val items = listOf(
            TreemapItem("a", 600L),
            TreemapItem("b", 300L),
            TreemapItem("c", 100L)
        )
        val rects = TreemapLayout.layout(items, 100f, 100f)
        assertEquals(3, rects.size)
        val totalArea = 10000.0
        for (rect in rects) {
            val weight = items.first { it.id == rect.id }.weight
            val expectedArea = totalArea * weight / 1000.0
            val area = rect.width.toDouble() * rect.height.toDouble()
            assertEquals(expectedArea, area, 0.5)
            assertTrue(rect.left >= -0.01f && rect.top >= -0.01f)
            assertTrue(rect.right <= 100.01f && rect.bottom <= 100.01f)
            assertTrue(rect.width > 0f && rect.height > 0f)
        }
    }

    @Test
    fun rectanglesDoNotOverlap() {
        val items = listOf(
            TreemapItem("a", 50L), TreemapItem("b", 25L), TreemapItem("c", 15L),
            TreemapItem("d", 7L), TreemapItem("e", 3L)
        )
        val rects = TreemapLayout.layout(items, 300f, 200f)
        assertEquals(items.size, rects.size)
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val a = rects[i]
                val b = rects[j]
                val overlapW = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val overlapH = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                assertTrue("Rects $i and $j overlap", overlapW <= 0.01f || overlapH <= 0.01f)
            }
        }
    }

    @Test
    fun zeroAndNegativeWeightsAreOmitted() {
        val rects = TreemapLayout.layout(
            listOf(TreemapItem("zero", 0L), TreemapItem("neg", -5L), TreemapItem("ok", 10L)),
            50f, 50f
        )
        assertEquals(1, rects.size)
        assertEquals("ok", rects.first().id)
    }

    @Test
    fun emptyInputAndInvalidSizeReturnEmpty() {
        assertTrue(TreemapLayout.layout(emptyList(), 100f, 100f).isEmpty())
        assertTrue(TreemapLayout.layout(listOf(TreemapItem("a", 1L)), 0f, 100f).isEmpty())
        assertTrue(TreemapLayout.layout(listOf(TreemapItem("a", 1L)), 100f, -1f).isEmpty())
    }

    @Test
    fun layoutIsDeterministicForTiedWeights() {
        val items = listOf(TreemapItem("b", 10L), TreemapItem("a", 10L), TreemapItem("c", 10L))
        val first = TreemapLayout.layout(items, 120f, 80f)
        val second = TreemapLayout.layout(items, 120f, 80f)
        assertEquals(first, second)
        assertEquals(listOf("a", "b", "c"), first.map { it.id })
    }
}
