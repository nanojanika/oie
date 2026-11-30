package ee.nano.data.local

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SavedPollenMeasurement
import ee.nano.util.IClock

interface MeasuredPollenCache {

    suspend fun save(rows: List<PollenMeasurement>)

    suspend fun read(station: PollenStation, indicators: List<Int>, startIso: String, endIso: String): List<PollenMeasurement>

    object None : MeasuredPollenCache {
        override suspend fun save(rows: List<PollenMeasurement>) = Unit

        override suspend fun read(station: PollenStation, indicators: List<Int>, startIso: String, endIso: String): List<PollenMeasurement> =
            emptyList()
    }
}

class RoomMeasuredPollenCache(
    private val dao: MeasuredPollenDao,
    private val clock: IClock
) : MeasuredPollenCache {

    override suspend fun save(rows: List<PollenMeasurement>) {
        val savedAt = clock.nowMillis()
        val saved = rows
            .filterNot { it.isForecast }
            .sortedBy { it.measured }
            .distinctBy { Triple(it.station, it.indicator, it.date) }
            .map { SavedPollenMeasurement(it.station, it.indicator, it.date, it.measured, it.value, it.id, savedAt) }
        if (saved.isNotEmpty()) dao.saveMeasuredPollen(saved)
    }

    override suspend fun read(station: PollenStation, indicators: List<Int>, startIso: String, endIso: String): List<PollenMeasurement> =
        dao.getMeasuredPollen(station.id, indicators, startIso, endIso).map {
            PollenMeasurement(
                id = it.remoteId,
                measured = it.measured,
                value = it.value,
                station = it.station,
                indicator = it.indicator,
                fromSavedCopy = true
            )
        }
}
