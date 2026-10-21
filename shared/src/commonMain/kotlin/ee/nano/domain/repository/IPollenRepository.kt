package ee.nano.domain.repository

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement

interface IPollenRepository {

    suspend fun getPollenData(
        range:   String,
        station: PollenStation = PollenStation.DEFAULT
    ): List<PollenMeasurement>

    suspend fun getPollenDataCustom(
        indicators: String,
        range:      String,
        station:    PollenStation = PollenStation.DEFAULT
    ): List<PollenMeasurement>

    suspend fun getPollenDataForMonth(
        year:    Int,
        month:   Int,
        station: PollenStation = PollenStation.DEFAULT
    ): List<PollenMeasurement>

    suspend fun getPollenDataFresh(
        range:   String,
        station: PollenStation = PollenStation.DEFAULT
    ): List<PollenMeasurement> = getPollenData(range, station)
}
