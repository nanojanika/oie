package ee.nano.data.remote

import io.ktor.client.HttpClient

interface PollenApiService {
    suspend fun getPollenData(
        indicators: String,
        range: String,
        resolution: String = "*",
        stations: String = "23",
        type: String = "POLLEN"
    ): List<PollenMeasurementDto>
}

class KtorPollenApiService(
    private val client: HttpClient,
    private val baseUrl: String = OHUSEIRE_BASE_URL
) : PollenApiService {

    init {
        require(baseUrl.endsWith("/")) { "baseUrl must end in /: $baseUrl" }
    }

    override suspend fun getPollenData(
        indicators: String,
        range: String,
        resolution: String,
        stations: String,
        type: String
    ): List<PollenMeasurementDto> = client.getJson(
        baseUrl + "api/monitoring/et",
        "indicators" to indicators,
        "range" to range,
        "resolution" to resolution,
        "stations" to stations,
        "type" to type
    )
}
