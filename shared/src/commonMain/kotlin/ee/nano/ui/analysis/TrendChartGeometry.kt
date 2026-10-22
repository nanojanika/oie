package ee.nano.ui.analysis

internal fun trendDayX(index: Int, count: Int, width: Float, inset: Float): Float {
    if (count <= 1) return width / 2f
    val edge = inset.coerceIn(0f, width / 2f)
    return edge + index * trendDayStep(count, width, edge)
}

internal fun trendLabelIndices(count: Int, step: Float, minGap: Int): List<Int> {
    val indices = mutableListOf<Int>()
    var next = 0f
    for (i in 0 until count) {
        if (i >= next.toInt()) {
            indices.add(i)
            next += step.coerceAtLeast(1f)
        }
    }
    val last = count - 1
    val previous = indices.lastOrNull()
    if (previous != null && previous != last) {
        when {
            last - previous >= minGap.coerceAtLeast(1) -> indices.add(last)
            indices.size > 1 -> indices[indices.lastIndex] = last
        }
    }
    return indices
}

internal fun trendDayStep(count: Int, width: Float, inset: Float): Float {
    if (count <= 1) return width
    val edge = inset.coerceIn(0f, width / 2f)
    return (width - 2 * edge) / (count - 1)
}

internal fun symptomDayMarkerCorners(x: Float, y: Float, radius: Float): List<Pair<Float, Float>> =
    listOf(x to y - radius, x + radius to y, x to y + radius, x - radius to y)
