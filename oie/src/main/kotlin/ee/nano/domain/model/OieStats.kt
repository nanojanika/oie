package ee.nano.domain.model

import ee.nano.domain.enum.OieTrend

data class OieStats(
    val indicatorId: Int,
    val maxValue: Float,
    val avgValue: Float,
    val peakDate: String,
    val totalReadings: Int,
    val trend: OieTrend,
    val dataPoints: List<Pair<String, Float>>
)
