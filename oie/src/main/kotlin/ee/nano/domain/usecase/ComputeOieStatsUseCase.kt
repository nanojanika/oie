package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.enum.SortMode
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.OieStats
import ee.nano.util.DateUtils

class ComputeOieStatsUseCase {

    data class Result(
        val stats: Map<Int, OieStats>,
        val sortedIndicatorIds: List<Int>
    )

    operator fun invoke(measurements: List<OieMeasurement>, sortMode: SortMode): Result {
        val stats = computeStats(measurements)
        val sorted = sortIndicators(stats, sortMode)
        return Result(stats, sorted)
    }

    fun computeStats(measurements: List<OieMeasurement>): Map<Int, OieStats> {
        return measurements
            .groupBy { it.indicator }
            .mapValues { (indicatorId, readings) ->
                val dataPoints = readings
                    .sortedBy { it.measured }
                    .map { m -> Pair(m.measured.take(10), m.value.toFloatOrNull() ?: 0f) }

                val floatValues = dataPoints.map { it.second }
                val maxVal = floatValues.maxOrNull() ?: 0f
                val avgVal = if (floatValues.isEmpty()) 0f else floatValues.average().toFloat()

                val peakPair = dataPoints.maxByOrNull { it.second }
                val peakDate = DateUtils.isoToDisplay(peakPair?.first ?: "")

                val mid = floatValues.size / 2
                val firstAvg  = if (mid > 0) floatValues.take(mid).average() else 0.0
                val secondAvg = if (floatValues.size - mid > 0) floatValues.drop(mid).average() else 0.0
                val trend = when {
                    secondAvg > firstAvg * 1.15 -> OieTrend.UP
                    secondAvg < firstAvg * 0.85 -> OieTrend.DOWN
                    else                         -> OieTrend.STABLE
                }

                OieStats(
                    indicatorId   = indicatorId,
                    maxValue      = maxVal,
                    avgValue      = avgVal,
                    peakDate      = peakDate,
                    totalReadings = readings.size,
                    trend         = trend,
                    dataPoints    = dataPoints
                )
            }
    }

    fun sortIndicators(stats: Map<Int, OieStats>, mode: SortMode): List<Int> =
        when (mode) {
            SortMode.BY_VALUE -> stats.keys.sortedByDescending { stats[it]?.maxValue ?: 0f }
            SortMode.BY_NAME  -> stats.keys.sortedBy {
                OieIndicator.fromId(it)?.displayNameEt ?: "Ω$it"
            }
            SortMode.BY_TREND -> stats.keys.sortedWith(
                compareByDescending<Int> {
                    when (stats[it]?.trend) {
                        OieTrend.UP     -> 2
                        OieTrend.STABLE -> 1
                        else               -> 0
                    }
                }.thenByDescending { stats[it]?.maxValue ?: 0f }
            )
        }
}
