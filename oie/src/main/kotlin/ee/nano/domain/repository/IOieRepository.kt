package ee.nano.domain.repository

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieMeasurement

interface IOieRepository {

    suspend fun getOieData(
        range:   String,
        station: OieStation = OieStation.DEFAULT
    ): List<OieMeasurement>

    suspend fun getOieDataCustom(
        indicators: String,
        range:      String,
        station:    OieStation = OieStation.DEFAULT
    ): List<OieMeasurement>

    suspend fun getOieDataForMonth(
        year:    Int,
        month:   Int,
        station: OieStation = OieStation.DEFAULT
    ): List<OieMeasurement>

    suspend fun getOieDataFresh(
        range:   String,
        station: OieStation = OieStation.DEFAULT
    ): List<OieMeasurement> = getOieData(range, station)
}
