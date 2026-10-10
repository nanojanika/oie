package ee.nano.data.remote

import ee.nano.domain.model.OieMeasurement
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

@Serializable
data class OieMeasurementDto(
    val id: Int? = null,
    val measured: String,
    val value: String,
    val station: Int,
    val indicator: Int
)

fun OieMeasurementDto.toDomain(): OieMeasurement? {
    if (!startsWithIsoDay(measured)) return null
    return OieMeasurement(
        id = id,
        measured = measured,
        value = value,
        station = station,
        indicator = indicator,
        isForecast = false
    )
}

private fun startsWithIsoDay(measured: String): Boolean = try {
    LocalDate.parse(measured.take(ISO_DATE_LENGTH), DateTimeFormatter.ISO_LOCAL_DATE)
    true
} catch (_: DateTimeParseException) {
    false
}

private const val ISO_DATE_LENGTH = 10
