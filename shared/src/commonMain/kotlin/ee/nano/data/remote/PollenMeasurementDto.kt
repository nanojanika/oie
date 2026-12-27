package ee.nano.data.remote

import ee.nano.domain.model.PollenMeasurement
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class PollenMeasurementDto(
    val id: Int? = null,
    val measured: String,
    val value: String,
    val station: Int,
    val indicator: Int
)

fun PollenMeasurementDto.toDomain(): PollenMeasurement? {
    if (!startsWithIsoDay(measured)) return null
    return PollenMeasurement(
        id = id,
        measured = measured,
        value = value,
        station = station,
        indicator = indicator,
        isForecast = false
    )
}

private fun startsWithIsoDay(measured: String): Boolean =
    LocalDate.Formats.ISO.parseOrNull(measured.take(ISO_DATE_LENGTH)) != null

private const val ISO_DATE_LENGTH = 10
