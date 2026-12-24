package com.ni6hant.storage_analyzer.domain.treemap

data class TreemapItem(val id: String, val weight: Long)

data class TreemapRect(
    val id: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val contains: (Float, Float) -> Boolean = { x, y -> x >= left && x <= right && y >= top && y <= bottom }
}

/**
 * Deterministic squarified treemap layout (ARCHITECTURE.md section 8, FR-018).
 * Rectangle area is proportional to weight. Items with weight <= 0 are omitted.
 */
object TreemapLayout {
    fun layout(items: List<TreemapItem>, width: Float, height: Float): List<TreemapRect> {
        if (width <= 0f || height <= 0f) return emptyList()
        val positive = items.filter { it.weight > 0L }.sortedWith(
            compareByDescending<TreemapItem> { it.weight }.thenBy { it.id }
        )
        if (positive.isEmpty()) return emptyList()
        val totalWeight = positive.sumOf { it.weight }.toDouble()
        if (totalWeight <= 0.0) return emptyList()
        val scale = width.toDouble() * height.toDouble() / totalWeight
        val pending = positive.map { it.id to it.weight.toDouble() * scale }.toMutableList()
        val result = ArrayList<TreemapRect>(pending.size)

        var x = 0.0
        var y = 0.0
        var w = width.toDouble()
        var h = height.toDouble()

        while (pending.isNotEmpty() && w > 0.0 && h > 0.0) {
            val side = minOf(w, h)
            val row = ArrayList<Pair<String, Double>>()
            var rowSum = 0.0
            while (pending.isNotEmpty()) {
                val next = pending.first()
                if (row.isEmpty()) {
                    row.add(next); rowSum += next.second; pending.removeAt(0)
                    continue
                }
                val worstNow = worst(row.map { it.second }, rowSum, side)
                val candidate = row.map { it.second } + next.second
                val worstNext = worst(candidate, rowSum + next.second, side)
                if (worstNext <= worstNow) {
                    row.add(next); rowSum += next.second; pending.removeAt(0)
                } else break
            }
            val rowArea = rowSum
            if (w >= h) {
                val stripWidth = (rowArea / h).coerceAtMost(w)
                var cy = y
                for ((id, area) in row) {
                    val itemHeight = if (stripWidth > 0.0) area / stripWidth else 0.0
                    result += TreemapRect(id, x.toFloat(), cy.toFloat(), (x + stripWidth).toFloat(), (cy + itemHeight).toFloat())
                    cy += itemHeight
                }
                x += stripWidth
                w -= stripWidth
            } else {
                val stripHeight = (rowArea / w).coerceAtMost(h)
                var cx = x
                for ((id, area) in row) {
                    val itemWidth = if (stripHeight > 0.0) area / stripHeight else 0.0
                    result += TreemapRect(id, cx.toFloat(), y.toFloat(), (cx + itemWidth).toFloat(), (y + stripHeight).toFloat())
                    cx += itemWidth
                }
                y += stripHeight
                h -= stripHeight
            }
        }
        return result
    }

    private fun worst(areas: List<Double>, sum: Double, side: Double): Double {
        if (areas.isEmpty() || sum <= 0.0 || side <= 0.0) return Double.MAX_VALUE
        val maxArea = areas.max()
        val minArea = areas.min()
        val sideSq = side * side
        val sumSq = sum * sum
        return maxOf(sideSq * maxArea / sumSq, sumSq / (sideSq * minArea))
    }
}
