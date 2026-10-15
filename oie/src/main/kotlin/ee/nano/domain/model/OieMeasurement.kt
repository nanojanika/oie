package ee.nano.domain.model

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity

data class OieMeasurement(
    val id: Int? = null,
    val measured: String,
    val value: String,
    val station: Int,
    val indicator: Int,
    val isForecast: Boolean = false
) {
    val date: String = measured.take(ISO_DATE_LENGTH)

    val concentration: Float? = parseConcentration(value)

    private companion object {
        const val ISO_DATE_LENGTH = 10

        fun parseConcentration(text: String): Float? =
            text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }
    }
}

fun OieMeasurement.isPlaceholderValue(): Boolean =
    value == "0" || value == "Ei tuvastatud" || value.isBlank()

fun List<OieMeasurement>.lastMeasuredDay(today: String): String? =
    filter { it.value.isNotBlank() }
        .map { it.date to it }
        .filter { (date, row) -> date < today || (date == today && !row.isPlaceholderValue()) }
        .maxOfOrNull { it.first }

fun List<OieMeasurement>.dominantReading(): OieMeasurement? = maxByOrNull { it.concentration ?: 0f }

fun List<OieMeasurement>.dominantSeverity(): OieSeverity {
    val dominant = dominantReading()
    return OieSeverity.fromMeasured(dominant?.concentration ?: 0f, dominant?.let { OieIndicator.fromId(it.indicator) })
}

fun List<OieMeasurement>.dayTotal(): Int = dayTotalOf(map { it.concentration?.toDouble() })

fun List<OieMeasurement>.totalSeverity(): OieSeverity = OieSeverity.fromDayTotal(dayTotal())
