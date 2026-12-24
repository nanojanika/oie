package ee.nano.data.remote

import ee.nano.data.local.MeasuredPollenCache
import ee.nano.data.local.MeasuredPollenYearFillSetup
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.isPlaceholderValue
import ee.nano.domain.model.remoteErrorKind
import ee.nano.domain.repository.IPollenRepository
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.datetime.YearMonth
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class PollenRepository(
    private val api: PollenApiService,
    private val clock: IClock,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher,
    private val savedCopy: MeasuredPollenCache = MeasuredPollenCache.None,
    yearFillSetup: MeasuredPollenYearFillSetup? = null
) : IPollenRepository {

    override suspend fun getPollenData(
        range:   String,
        station: PollenStation
    ): List<PollenMeasurement> = fetch(MEASURED_INDICATORS, range, station)

    override suspend fun getPollenDataCustom(
        indicators: String,
        range:      String,
        station:    PollenStation
    ): List<PollenMeasurement> = fetch(indicators, range, station)

    override suspend fun getPollenDataForMonth(
        year:    Int,
        month:   Int,
        station: PollenStation
    ): List<PollenMeasurement> {
        val lastDay = YearMonth(year, month).numberOfDays
        val mm = month.toString().padStart(2, '0')
        val dd = lastDay.toString().padStart(2, '0')
        val range = "01.$mm.$year,$dd.$mm.$year"
        return getPollenData(range, station)
    }

    private suspend fun fetch(
        indicators: String,
        range:      String,
        station:    PollenStation,
        fresh:      Boolean = false
    ): List<PollenMeasurement> {
        val request = Request(indicators, station, fresh)
        val rows = request.rows(range)
        if (rows.isEmpty() && request.servedKept) return Request(indicators, station, fresh = true).rows(range)
        return rows
    }

    private suspend fun fillSavedCopy(station: PollenStation, startIso: String, endIso: String): List<PollenMeasurement> =
        Request(MEASURED_INDICATORS, station, fresh = true, background = true).rows(apiRange(startIso, endIso))

    private inner class Request(
        val indicators: String,
        val station: PollenStation,
        val fresh: Boolean,
        val background: Boolean = false
    ) {
        @Volatile var servedKept = false
            private set

        @Volatile private var answeredNow = false

        suspend fun rows(range: String): List<PollenMeasurement> {
            val bounds = range.split(",").mapNotNull { DateUtils.displayToIso(it.trim()) }
            val today = DateUtils.today(clock)
            val liveStart = DateUtils.addDays(today, -(LIVE_WINDOW_DAYS - 1))
            val rows = if (bounds.size != 2) call(range) else {
                val (startIso, endIso) = bounds
                when {
                    startIso > today -> emptyList()
                    endIso < liveStart -> dropArchivePadding(call(range))
                    startIso >= liveStart -> dropArchivePadding(live(range, startIso, endIso, today))
                    else -> split(startIso, endIso, liveStart, today)
                }
            }
            if (answeredNow) {
                save(rows, today)
                if (!background) yearFill?.request()
            }
            return rows.toList()
        }

        private suspend fun save(rows: List<PollenMeasurement>, today: String) {
            val measured = rows.filterNot { it.fromSavedCopy || it.isForecast || (it.isPlaceholderValue() && it.date >= today) }
            try {
                savedCopy.save(measured)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (background) throw e
                AppLog.w(TAG, "Measured pollen could not be saved on the device", e)
            }
        }

        private suspend fun savedRows(range: String): List<PollenMeasurement> {
            val bounds = range.split(",").mapNotNull { DateUtils.displayToIso(it.trim()) }
            if (bounds.size != 2) return emptyList()
            val ids = indicators.split(",").mapNotNull { it.trim().toIntOrNull() }
            return try {
                savedCopy.read(station, ids, bounds[0], bounds[1])
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Saved measured pollen could not be read", e)
                emptyList()
            }
        }

        private suspend fun split(startIso: String, endIso: String, liveStart: String, today: String) = coroutineScope {
            val archive = async { part { call(apiRange(startIso, DateUtils.addDays(liveStart, -1))) } }
            val live = async { part { live(apiRange(liveStart, endIso), liveStart, endIso, today) } }
            val parts = listOf(archive.await(), live.await())
            val failure = parts.firstNotNullOfOrNull { it.failure }
            if (failure != null && parts.none { part -> part.rows.any { it.fromSavedCopy } }) throw failure
            dropArchivePadding(parts.first().rows.filter { it.date < liveStart } + parts.last().rows)
        }

        private suspend fun part(fetch: suspend () -> List<PollenMeasurement>): RangePart = try {
            RangePart(fetch())
        } catch (e: RemoteFetchException) {
            RangePart(emptyList(), e)
        }

        private suspend fun live(range: String, startIso: String, endIso: String, today: String): List<PollenMeasurement> =
            if (endIso == today) call(range) else call(apiRange(startIso, today)).filter { it.date <= endIso }

        private suspend fun call(range: String): List<PollenMeasurement> {
            val served = try {
                (if (background) backgroundFetches else fetches).get(FetchKey(indicators, range, station), fresh) {
                    apiCall { api.getPollenData(indicators = indicators, range = range, stations = station.stationId) }
                        .getOrThrow()
                        .mapNotNull { it.toDomain() }
                }
            } catch (e: RemoteFetchException) {
                if (background) throw e
                val saved = savedRows(range)
                if (saved.isEmpty()) throw e
                AppLog.w(TAG, "Ohuseire failed; serving the saved measured pollen", e)
                return saved
            }
            if (served.kept) servedKept = true else answeredNow = true
            return served.value
        }
    }

    private fun apiRange(startIso: String, endIso: String) =
        "${DateUtils.isoToApiFormat(startIso)},${DateUtils.isoToApiFormat(endIso)}"

    private fun dropArchivePadding(rows: List<PollenMeasurement>): List<PollenMeasurement> {
        if (rows.any { it.id != null }) return rows
        val lastPublishedDay = rows
            .filter { it.value != "0" && it.value.isNotBlank() }
            .maxOfOrNull { it.date }
            ?: return emptyList()
        return rows.filter { it.date <= lastPublishedDay }
    }

    companion object {
        private const val TAG = "PollenRepository"

        const val MEASURED_INDICATORS = "44,47,48,49,51,57,59,62"

        const val LIVE_WINDOW_DAYS = 14
    }

    override suspend fun getPollenDataFresh(
        range:   String,
        station: PollenStation
    ): List<PollenMeasurement> = fetch(MEASURED_INDICATORS, range, station, fresh = true)

    private val fetches = SharedFetches<FetchKey, List<PollenMeasurement>>(
        scope = scope,
        dispatcher = ioDispatcher,
        clock = clock,
        limits = SharedFetchLimits(timeout = Sharing.FETCH_TIMEOUT, maxEntries = Sharing.MAX_KEPT_PIECES),
        failure = ::callerFailure,
        keep = { it.isNotEmpty() }
    )

    private val backgroundFetches = SharedFetches<FetchKey, List<PollenMeasurement>>(
        scope = scope,
        dispatcher = ioDispatcher,
        clock = clock,
        limits = SharedFetchLimits(timeout = Sharing.BACKGROUND_FETCH_TIMEOUT, maxEntries = 1),
        failure = ::callerFailure,
        keep = { false }
    )

    private val yearFill = yearFillSetup?.let { setup ->
        MeasuredPollenYearFill(setup = setup, clock = clock, scope = scope, dispatcher = ioDispatcher, fetch = ::fillSavedCopy)
    }

    private fun callerFailure(shared: Throwable): RemoteFetchException = when (shared) {
        is CancellationException -> RemoteFetchException(RemoteErrorKind.OFFLINE, "Ohuseire fetch was cancelled", shared)
        else -> RemoteFetchException(shared.remoteErrorKind(), shared.message ?: "Ohuseire fetch failed", shared)
    }

    private class RangePart(val rows: List<PollenMeasurement>, val failure: RemoteFetchException? = null)

    private data class FetchKey(val indicators: String, val range: String, val station: PollenStation)

    internal object Sharing {
        private const val FETCH_TIMEOUT_SECONDS = 20L

        val FETCH_TIMEOUT: Duration = FETCH_TIMEOUT_SECONDS.seconds

        private const val BACKGROUND_FETCH_TIMEOUT_SECONDS = 60L

        val BACKGROUND_FETCH_TIMEOUT: Duration = BACKGROUND_FETCH_TIMEOUT_SECONDS.seconds

        private const val PIECES_PER_RANGE = 2

        private const val SPARE_PIECES = 2

        val MAX_KEPT_PIECES = PollenStation.entries.size * PIECES_PER_RANGE + SPARE_PIECES
    }
}
