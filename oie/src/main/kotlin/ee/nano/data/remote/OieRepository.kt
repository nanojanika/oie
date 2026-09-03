package ee.nano.data.remote

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.repository.IOieRepository
import java.time.YearMonth

class OieRepository(private val api: OieApiService) : IOieRepository {

    override suspend fun getOieData(
        range:   String,
        station: OieStation
    ): List<OieMeasurement> {
        return api.getOieData(
            indicators = "44,47,48,49,51,57,59,62",
            range      = range,
            stations   = station.stationId
        )
    }

    override suspend fun getOieDataCustom(
        indicators: String,
        range:      String,
        station:    OieStation
    ): List<OieMeasurement> {
        return api.getOieData(
            indicators = indicators,
            range      = range,
            stations   = station.stationId
        )
    }

    override suspend fun getOieDataForMonth(
        year:    Int,
        month:   Int,
        station: OieStation
    ): List<OieMeasurement> {
        val lastDay = YearMonth.of(year, month).lengthOfMonth()
        val mm = month.toString().padStart(2, '0')
        val dd = lastDay.toString().padStart(2, '0')
        val range = "01.$mm.$year,$dd.$mm.$year"
        return getOieData(range, station)
    }
}
