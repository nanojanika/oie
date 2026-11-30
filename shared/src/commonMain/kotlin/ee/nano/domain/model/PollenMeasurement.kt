package ee.nano.domain.model

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity

data class PollenMeasurement(
    val id: Int? = null,
    val measured: String,
    val value: String,
    val station: Int,
    val indicator: Int,
    val isForecast: Boolean = false,
    val fromSavedCopy: Boolean = false
) {
    val date: String = measured.take(ISO_DATE_LENGTH)

    val concentration: Float? = parseConcentration(value)

    private companion object {
        const val ISO_DATE_LENGTH = 10

        fun parseConcentration(text: String): Float? =
            text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }
    }
}

fun PollenMeasurement.isPlaceholderValue(): Boolean =
    value == "0" || value == "Ei tuvastatud" || value.isBlank()

fun List<PollenMeasurement>.lastMeasuredDay(today: String): String? =
    filter { it.value.isNotBlank() }
        .map { it.date to it }
        .filter { (date, row) -> date < today || (date == today && !row.isPlaceholderValue()) }
        .maxOfOrNull { it.first }

fun List<PollenMeasurement>.savedCopyUpTo(): String? =
    filter { it.fromSavedCopy && !it.isForecast }.maxOfOrNull { it.date }

fun List<PollenMeasurement>.dominantReading(): PollenMeasurement? = maxByOrNull { it.concentration ?: 0f }

fun List<PollenMeasurement>.dominantSeverity(): PollenSeverity {
    val dominant = dominantReading()
    return PollenSeverity.fromMeasured(dominant?.concentration ?: 0f, dominant?.let { PollenIndicator.fromId(it.indicator) })
}

fun List<PollenMeasurement>.dayTotal(): Int = dayTotalOf(map { it.concentration?.toDouble() })

fun List<PollenMeasurement>.totalSeverity(): PollenSeverity = PollenSeverity.fromDayTotal(dayTotal())
