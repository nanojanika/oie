package ee.nano.data.repository

import ee.nano.data.remote.OieForecastFirestoreDataSource
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.repository.IOieForecastRepository

class OieForecastRepository(
    private val dataSource: OieForecastFirestoreDataSource
) : IOieForecastRepository {
    override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? =
        dataSource.getLatestForecast(locationId)
}
