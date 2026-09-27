package ee.nano.domain.repository

import ee.nano.domain.model.OieForecastSnapshot

interface IOieForecastRepository {
    suspend fun getLatestForecast(locationId: String): OieForecastSnapshot?

    fun invalidate(locationId: String) {}
}
