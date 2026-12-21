package ee.nano.ui.analysis

import kotlin.math.ceil
import kotlin.math.roundToLong

private const val TREND_Y_INTERVALS = 4

private const val THOUSAND = 1000L

private const val DECIMAL_BASE = 10f

private const val HALF_DECADE = 5f

private val NICE_STEPS = listOf(1f, 2f, HALF_DECADE, DECIMAL_BASE)

private const val MIN_BADGE_RADIUS_DP = 8f

private const val MIN_BADGE_CENTER_DP = 10f

private const val BADGE_TOP_MARGIN_DP = 2f

private const val BADGE_FILL_OF_DIGIT_HEIGHT = 0.75f

private const val MIN_FIRST_ICON_OFFSET_DP = 20f

private const val MIN_ICON_STEP_DP = 14f

private const val ICON_GAP_DP = 1f

internal data class SymptomDayTopLayout(val badgeRadius: Float, val badgeCenterY: Float, val iconBaselines: List<Float>)

internal fun symptomDayTopLayout(
    pxPerDp: Float,
    digitHeight: Float,
    iconAscent: Float,
    iconDescent: Float,
    iconCount: Int
): SymptomDayTopLayout {
    val radius = maxOf(MIN_BADGE_RADIUS_DP * pxPerDp, digitHeight * BADGE_FILL_OF_DIGIT_HEIGHT)
    val center = maxOf(MIN_BADGE_CENTER_DP * pxPerDp, radius + BADGE_TOP_MARGIN_DP * pxPerDp)
    val gap = ICON_GAP_DP * pxPerDp
    val first = maxOf(center + MIN_FIRST_ICON_OFFSET_DP * pxPerDp, center + radius + gap - iconAscent)
    val step = maxOf(MIN_ICON_STEP_DP * pxPerDp, iconDescent - iconAscent)
    return SymptomDayTopLayout(radius, center, List(iconCount) { first + it * step })
}

internal data class TrendYAxis(val top: Float, val ticks: List<Float>)

internal fun trendYAxis(maxValue: Float): TrendYAxis {
    if (!maxValue.isFinite() || maxValue <= 0f) return TrendYAxis(top = 1f, ticks = emptyList())
    val rawStep = maxValue / TREND_Y_INTERVALS
    var magnitude = 1f
    while (magnitude * DECIMAL_BASE <= rawStep) magnitude *= DECIMAL_BASE
    val step = NICE_STEPS.map { it * magnitude }.first { it >= rawStep }
    val intervals = ceil(maxValue / step).toInt().coerceAtLeast(1)
    return TrendYAxis(top = intervals * step, ticks = (intervals downTo 0).map { it * step })
}

internal fun trendYAxisLabel(tick: Float): String {
    val whole = tick.roundToLong()
    return if (whole >= THOUSAND && whole % THOUSAND == 0L) "${whole / THOUSAND}k" else whole.toString()
}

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
