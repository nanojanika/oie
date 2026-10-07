package ee.nano.domain.model



import kotlinx.serialization.Serializable

@Serializable
data class OieMeasurement(
    val id: Int? = null,
    val measured: String,
    val value: String,
    val station: Int,
    val indicator: Int,
    val isForecast: Boolean = false
)

fun OieMeasurement.isPlaceholderValue(): Boolean =
    value == "0" || value == "Ei tuvastatud" || value.isBlank()

fun List<OieMeasurement>.lastMeasuredDay(today: String): String? =
    filter { it.value.isNotBlank() }
        .map { it.measured.take(10) to it }
        .filter { (date, row) -> date < today || (date == today && !row.isPlaceholderValue()) }
        .maxOfOrNull { it.first }
