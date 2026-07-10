package ee.nano.data.repository

import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.repository.IOieForecastRepository

class OieForecastRepository(
    private val dataSource: OpenMeteoRemoteDataSource
) : IOieForecastRepository {
    override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? =
        dataSource.getLatestForecast(locationId)
}
