package ee.nano.domain.model

import ee.nano.domain.enum.PollenTrend

data class PollenDataPoint(
    val date: String,
    val value: Float,
    val isForecast: Boolean = false
)

data class PollenStats(
    val indicatorId: Int,
    val maxValue: Float,
    val avgValue: Float,
    val peakDate: String,
    val totalReadings: Int,
    val trend: PollenTrend,
    val dataPoints: List<PollenDataPoint>
)
