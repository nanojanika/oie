package ee.nano.data.remote

import ee.nano.domain.model.OieMeasurement
import kotlinx.serialization.Serializable

@Serializable
data class OieMeasurementDto(
    val id: Int? = null,
    val measured: String,
    val value: String,
    val station: Int,
    val indicator: Int
)

fun OieMeasurementDto.toDomain(): OieMeasurement = OieMeasurement(
    id = id,
    measured = measured,
    value = value,
    station = station,
    indicator = indicator,
    isForecast = false
)
