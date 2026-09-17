package ee.nano.domain.model



import kotlinx.serialization.Serializable

@Serializable
data class OieMeasurement(
    val id: Int? = null,
    val measured: String,
    val value: String,
    val station: Int,
    val indicator: Int,
    val isForecast: Boolean = false,
    val staleAfter: String? = null,
    val hardExpiresAt: String? = null,
    val isStale: Boolean = false
)
