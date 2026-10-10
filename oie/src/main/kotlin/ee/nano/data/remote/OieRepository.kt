package ee.nano.data.remote

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.YearMonth

class OieRepository(
    private val api: OieApiService,
    private val clock: IClock = DefaultClock()
) : IOieRepository {

    override suspend fun getOieData(
        range:   String,
        station: OieStation
    ): List<OieMeasurement> = fetch(MEASURED_INDICATORS, range, station)

    override suspend fun getOieDataCustom(
        indicators: String,
        range:      String,
        station:    OieStation
    ): List<OieMeasurement> = fetch(indicators, range, station)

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

    private suspend fun fetch(
        indicators: String,
        range:      String,
        station:    OieStation
    ): List<OieMeasurement> {
        val bounds = range.split(",").mapNotNull { DateUtils.displayToIso(it.trim()) }
        val liveStart = DateUtils.addDays(DateUtils.today(clock), -(LIVE_WINDOW_DAYS - 1))
        if (bounds.size != 2) return call(indicators, range, station)
        if (bounds[1] < liveStart || bounds[0] >= liveStart) {
            return dropArchivePadding(call(indicators, range, station))
        }
        val (startIso, endIso) = bounds
        val archiveEnd = DateUtils.addDays(liveStart, -1)
        return coroutineScope {
            val archive = async { call(indicators, apiRange(startIso, archiveEnd), station) }
            val live = async { call(indicators, apiRange(liveStart, endIso), station) }
            val archiveRows = archive.await().filter { it.measured.take(10) < liveStart }
            dropArchivePadding(archiveRows + live.await())
        }
    }

    private suspend fun call(indicators: String, range: String, station: OieStation): List<OieMeasurement> =
        apiCall { api.getOieData(indicators = indicators, range = range, stations = station.stationId) }
            .getOrThrow()
            .map { it.toDomain() }

    private fun apiRange(startIso: String, endIso: String) =
        "${DateUtils.isoToApiFormat(startIso)},${DateUtils.isoToApiFormat(endIso)}"

    private fun dropArchivePadding(rows: List<OieMeasurement>): List<OieMeasurement> {
        if (rows.any { it.id != null }) return rows
        val lastPublishedDay = rows
            .filter { it.value != "0" && it.value.isNotBlank() }
            .maxOfOrNull { it.measured.take(10) }
            ?: return emptyList()
        return rows.filter { it.measured.take(10) <= lastPublishedDay }
    }

    companion object {
        const val MEASURED_INDICATORS = "44,47,48,49,51,57,59,62"

        const val LIVE_WINDOW_DAYS = 14
    }
}
