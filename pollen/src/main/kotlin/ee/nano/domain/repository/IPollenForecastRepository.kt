package ee.nano.domain.repository

import ee.nano.domain.model.PollenForecastSnapshot

interface IPollenForecastRepository {
    suspend fun getLatestForecast(locationId: String): PollenForecastSnapshot?

    fun invalidate(locationId: String) {}
}
