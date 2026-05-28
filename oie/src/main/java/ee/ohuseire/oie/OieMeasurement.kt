package ee.ohuseire.oie

import kotlinx.serialization.Serializable

@Serializable
data class OieMeasurement(
    val id: Int? = null,
    val measured: String,
    val value: String,
    val station: Int,
    val indicator: Int
)
