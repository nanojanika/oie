package ee.nano.data.remote

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.Result
import ee.nano.domain.model.measuredIndicatorIds
import ee.nano.domain.model.measuredLookupRange
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.domain.usecase.LoadMeasuredOieUseCase
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.virtualTimeAppScope
import ee.nano.util.DateUtils
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OieRepositorySharingTest {

    private val clock = TestClock(Instant.parse("2026-10-07T05:00:00Z"))

    private val historical = "01.06.2026,02.06.2026"
    private val all = measuredIndicatorIds()
    private val ids = OieIndicator.entries.map { it.id }.toSet()

    private fun TestScope.repository(api: OieApiService, scope: CoroutineScope = virtualTimeAppScope(testScheduler)) =
        OieRepository(api, clock, scope, UnconfinedTestDispatcher(testScheduler))

    @Test
    fun `one Analuus load fetches each archive and live piece once for Tabel, Kattuvused and the timeline`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-05")
        val repository = repository(api)
        val merged = GetMergedOieDataUseCase(repository, NoForecast(), clock)
        val timeline = GetEffectivenessTimelineUseCase(repository, NoEvidence())
        val start = "2026-09-01"
        val end = "2026-10-04"

        val tabel = async { merged(ids, start, end, OieStation.TALLINN) }
        val kattuvused = async { merged.forStations(ids, start, end, listOf(OieStation.TALLINN)) }
        val analysis = async { timeline(start, end, PersonTarget.Self, OieStation.TALLINN) }
        awaitAll(tabel, kattuvused, analysis)

        assertEquals(listOf("$all|01.09.2026,23.09.2026|23", "$all|24.09.2026,07.10.2026|23"), api.calls.sorted())
        assertTrue(tabel.await().isNotEmpty())
        assertEquals(setOf(OieStation.TALLINN), kattuvused.await().perStation.keys)
        val days = (analysis.await() as Result.Success).data.timeline.map { it.date }
        assertEquals(DateUtils.generateDateSequence(start, end).toList(), days)

        merged(ids, start, end, OieStation.TALLINN)
        assertEquals(2, api.calls.size)
    }

    @Test
    fun `a load of every station for Kattuvused, Tabel and the timeline is kept whole and reloads without a call`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-05")
        val repository = repository(api)
        val merged = GetMergedOieDataUseCase(repository, NoForecast(), clock)
        val timeline = GetEffectivenessTimelineUseCase(repository, NoEvidence())
        suspend fun load() {
            merged.forStations(ids, "2026-09-01", "2026-10-04", OieStation.entries)
            merged(ids, "2026-09-01", "2026-10-04", OieStation.TALLINN)
            timeline("2026-09-01", "2026-10-04", PersonTarget.Self, OieStation.TALLINN)
        }

        load()
        assertEquals(OieStation.entries.size * 2, api.calls.size)
        assertTrue(OieRepository.Sharing.MAX_KEPT_PIECES >= OieStation.entries.size * 2)
        load()
        assertEquals(OieStation.entries.size * 2, api.calls.size)
    }

    @Test
    fun `MEASURED_INDICATORS is the domain's one measured indicator list`() {
        assertEquals(measuredIndicatorIds(), OieRepository.MEASURED_INDICATORS)
    }

    @Test
    fun `lag window with a live row after the end - the timeline's rows are the unshared ones`() = runTest {
        assertSharedRowsAreUnshared(OhuseireLikeApi(lastRealDay = "2026-10-06"), "2026-09-28", "2026-10-03", expectedCalls = 1)
    }

    @Test
    fun `lag window across the live boundary with zero last days - the rows are the unshared ones`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-10-06", zeroDays = setOf("2026-10-02", "2026-10-03"))
        assertSharedRowsAreUnshared(api, "2026-09-01", "2026-10-03", expectedCalls = 2)
    }

    @Test
    fun `end on today-14 - the timeline asks only the archive piece and drops its padding as before`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-09-20")
        val rows = assertSharedRowsAreUnshared(api, "2026-09-01", "2026-09-23", expectedCalls = 2)
        assertEquals("2026-09-20", rows.maxOf { it.date })
    }

    @Test
    fun `end on today - the timeline's request is the lookup's own`() = runTest {
        assertSharedRowsAreUnshared(OhuseireLikeApi(lastRealDay = "2026-10-06"), "2026-09-28", "2026-10-07", expectedCalls = 1)
    }

    @Test
    fun `a padding-only archive piece reads empty for every caller and is asked afresh, never served kept`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-08-01")
        val rows = assertSharedRowsAreUnshared(api, "2026-09-01", "2026-09-23", expectedCalls = 3)
        assertEquals(emptyList<OieMeasurement>(), rows)
    }

    @Test
    fun `end on today-14 - a failing live piece after the end does not fail the timeline`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-09-20", failLive = true)
        val repository = repository(api)
        val merged = GetMergedOieDataUseCase(repository, NoForecast(), clock)

        val kattuvused = merged.forStations(ids, "2026-09-01", "2026-09-23", listOf(OieStation.TALLINN))
        val analysis = GetEffectivenessTimelineUseCase(repository, NoEvidence())("2026-09-01", "2026-09-23", PersonTarget.Self, OieStation.TALLINN)

        assertEquals(setOf(OieStation.TALLINN), kattuvused.failedStations)
        assertTrue("got $analysis", analysis is Result.Success)
        assertEquals(OieIndicator.ALTERNARIA, (analysis as Result.Success).data.timeline.first().dominantOie)
    }

    private suspend fun TestScope.assertSharedRowsAreUnshared(
        api: OhuseireLikeApi,
        start: String,
        end: String,
        expectedCalls: Int
    ): List<OieMeasurement> {
        val shared = repository(api)
        val range = "${DateUtils.isoToApiFormat(start)},${DateUtils.isoToApiFormat(end)}"
        shared.getOieDataCustom(all, measuredLookupRange(start, end, DateUtils.today(clock)), OieStation.TALLINN)

        val rows = shared.getOieData(range, OieStation.TALLINN)

        val unshared = repository(api.copy()).getOieData(range, OieStation.TALLINN)
        assertEquals(unshared, rows)
        assertEquals(api.calls.toString(), expectedCalls, api.calls.size)
        return rows
    }

    @Test
    fun `concurrent callers of one key share one call, each with its own list`() = runTest {
        val api = GatedApi()
        val repository = repository(api)

        val first = async { repository.getOieData(historical, OieStation.TALLINN) }
        val second = async { repository.getOieData(historical, OieStation.TALLINN) }
        runCurrent()
        assertEquals(1, api.calls.size)
        api.gate.complete(rows("2026-06-01"))

        assertEquals(listOf("2026-06-01"), first.await().map { it.date })
        assertEquals(first.await(), second.await())
        assertNotSame(first.await(), second.await())
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `a cancelled caller does not cancel the fetch for the other`() = runTest {
        val api = GatedApi()
        val repository = repository(api)

        val first = async { repository.getOieData(historical, OieStation.TALLINN) }
        val second = async { repository.getOieData(historical, OieStation.TALLINN) }
        runCurrent()
        first.cancel()
        runCurrent()
        api.gate.complete(rows("2026-06-01"))

        assertEquals(listOf("2026-06-01"), second.await().map { it.date })
        assertTrue(first.isCancelled)
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `when every caller has gone the fetch is cancelled and nothing late is kept`() = runTest {
        val api = GatedApi()
        val repository = repository(api)

        val only = async { repository.getOieData(historical, OieStation.TALLINN) }
        runCurrent()
        only.cancel()
        runCurrent()
        assertEquals(1, api.cancelled)

        api.gate.complete(rows("2026-06-01"))
        repository.getOieData(historical, OieStation.TALLINN)
        assertEquals(2, api.calls.size)
    }

    @Test
    fun `a failure reaches every in-flight caller as its own exception and the next call fetches again`() = runTest {
        val api = GatedApi()
        val repository = repository(api)

        val first = async { runCatching { repository.getOieData(historical, OieStation.TALLINN) } }
        val second = async { runCatching { repository.getOieData(historical, OieStation.TALLINN) } }
        runCurrent()
        api.gate.completeExceptionally(IOException("ohuseire unreachable"))

        val one = first.await().exceptionOrNull() as RemoteFetchException
        val other = second.await().exceptionOrNull() as RemoteFetchException
        assertNotSame(one, other)
        assertSame(one.cause, other.cause)
        assertEquals(RemoteErrorKind.OFFLINE, one.kind)
        assertFalse("no internal key in the message", one.message.orEmpty().contains("FetchKey"))
        assertEquals(1, api.calls.size)

        api.gate = CompletableDeferred(rows("2026-06-01"))
        assertEquals(listOf("2026-06-01"), repository.getOieData(historical, OieStation.TALLINN).map { it.date })
        assertEquals(2, api.calls.size)
    }

    @Test
    fun `a retry the moment a failure is seen starts a new fetch instead of receiving the old failure`() = runTest {
        val api = GatedApi()
        val repository = repository(api)

        val retried = async {
            runCatching { repository.getOieData(historical, OieStation.TALLINN) }
            api.gate = CompletableDeferred(rows("2026-06-02"))
            repository.getOieData(historical, OieStation.TALLINN)
        }
        runCurrent()
        api.gate.completeExceptionally(IOException("down"))

        assertEquals(listOf("2026-06-02"), retried.await().map { it.date })
        assertEquals(2, api.calls.size)
    }

    @Test
    fun `an answer is reused within the window and fetched again after it`() = runTest {
        val api = GatedApi().apply { gate.complete(rows("2026-06-01")) }
        val repository = repository(api)

        repository.getOieData(historical, OieStation.TALLINN)
        clock.now = clock.now.plusSeconds(29)
        repository.getOieData(historical, OieStation.TALLINN)
        assertEquals(1, api.calls.size)

        clock.now = clock.now.plusSeconds(2)
        repository.getOieData(historical, OieStation.TALLINN)
        assertEquals(2, api.calls.size)
    }

    @Test
    fun `another range, station or indicator set gets its own call`() = runTest {
        val api = GatedApi().apply { gate.complete(rows("2026-06-01")) }
        val repository = repository(api)

        repository.getOieData(historical, OieStation.TALLINN)
        repository.getOieData("01.06.2026,03.06.2026", OieStation.TALLINN)
        repository.getOieData(historical, OieStation.TARTU)
        repository.getOieDataCustom("48", historical, OieStation.TALLINN)

        assertEquals(4, api.calls.toSet().size)
        assertEquals(4, api.calls.size)
    }

    @Test
    fun `an empty answer is never reused`() = runTest {
        val api = GatedApi().apply { gate.complete(emptyList()) }
        val repository = repository(api)

        repository.getOieData(historical, OieStation.TALLINN)
        repository.getOieData(historical, OieStation.TALLINN)

        assertEquals(2, api.calls.size)
    }

    @Test
    fun `a silent station's empty live piece is asked again while its archive piece is reused`() = runTest {
        val api = OhuseireLikeApi(lastRealDay = "2026-09-10")
        val repository = repository(api)

        repository.getOieData("01.09.2026,07.10.2026", OieStation.TALLINN)
        repository.getOieData("01.09.2026,07.10.2026", OieStation.TALLINN)

        assertEquals(
            listOf("$all|01.09.2026,23.09.2026|23", "$all|24.09.2026,07.10.2026|23", "$all|24.09.2026,07.10.2026|23"),
            api.calls
        )
    }

    @Test
    fun `a refresh within the window fetches anew and its answer replaces the kept one`() = runTest {
        val api = GatedApi().apply { gate.complete(rows("2026-06-01")) }
        val repository = repository(api)

        repository.getOieData(historical, OieStation.TALLINN)
        api.gate = CompletableDeferred(rows("2026-06-02"))
        assertEquals(listOf("2026-06-02"), repository.getOieDataFresh(historical, OieStation.TALLINN).map { it.date })
        assertEquals(listOf("2026-06-02"), repository.getOieData(historical, OieStation.TALLINN).map { it.date })
        assertEquals(2, api.calls.size)
    }

    @Test
    fun `a refresh never joins a fetch that started before it, and the older answer does not overwrite it`() = runTest {
        val api = GatedApi()
        val repository = repository(api)
        val older = api.gate

        val plain = async { repository.getOieData(historical, OieStation.TALLINN) }
        runCurrent()
        api.gate = CompletableDeferred(rows("2026-06-02"))
        val refreshed = repository.getOieDataFresh(historical, OieStation.TALLINN)
        older.complete(rows("2026-06-01"))
        plain.await()

        assertEquals(listOf("2026-06-02"), refreshed.map { it.date })
        assertEquals(listOf("2026-06-02"), repository.getOieData(historical, OieStation.TALLINN).map { it.date })
        assertEquals(2, api.calls.size)
    }

    @Test
    fun `an Oietolm refresh within the window asks the station again`() = runTest {
        val api = GatedApi().apply { gate.complete(rows("2026-06-01")) }
        val load = LoadMeasuredOieUseCase(repository(api)) { DateUtils.today(clock) }

        load(historical, OieStation.TALLINN)
        load(historical, OieStation.TALLINN, refresh = true)

        assertEquals(2, api.calls.size)
    }

    @Test
    fun `a fetch ended by a cancelled scope fails the caller as an offline RemoteFetchException`() = runTest {
        val scope = virtualTimeAppScope(testScheduler).apply { cancel() }
        val api = GatedApi().apply { gate.complete(rows("2026-06-01")) }

        val thrown = runCatching { repository(api, scope).getOieData(historical, OieStation.TALLINN) }.exceptionOrNull()

        assertTrue("got $thrown", thrown is RemoteFetchException)
        assertEquals(RemoteErrorKind.OFFLINE, (thrown as RemoteFetchException).kind)
        assertEquals(0, api.calls.size)
    }

    @Test
    fun `a fetch that does not answer within the call timeout fails as offline`() = runTest {
        val api = GatedApi()
        val repository = repository(api)

        val caller = async { runCatching { repository.getOieData(historical, OieStation.TALLINN) } }
        runCurrent()
        advanceTimeBy(OieRepository.Sharing.FETCH_TIMEOUT.toMillis() + 1)

        val thrown = caller.await().exceptionOrNull()
        assertTrue("got $thrown", thrown is RemoteFetchException && thrown.kind == RemoteErrorKind.OFFLINE)
    }

    @Test
    fun `a failing fetch never fails its scope, so the scope need not be a supervisor`() = runTest {
        val scope = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
        val api = GatedApi().apply { gate.completeExceptionally(IOException("down")) }

        runCatching { repository(api, scope).getOieData(historical, OieStation.TALLINN) }

        assertTrue(scope.isActive)
        scope.cancel()
    }

    @Test
    fun `at most maxEntries answers are kept, the oldest dropped first`() = runTest {
        val fetches = SharedFetches<String, String>(
            scope = virtualTimeAppScope(testScheduler),
            dispatcher = UnconfinedTestDispatcher(testScheduler),
            clock = clock,
            limits = SharedFetchLimits(timeout = Duration.ofSeconds(20), maxEntries = 2),
            failure = { IOException("failed", it) }
        )
        val fetched = mutableListOf<String>()
        suspend fun get(key: String) = fetches.get(key) { fetched += key; key }.value

        get("a"); get("b"); get("c")
        get("c"); get("b")
        get("a")

        assertEquals(listOf("a", "b", "c", "a"), fetched)
    }

    private fun rows(vararg days: String) = days.map {
        OieMeasurementDto(id = null, measured = "$it 01:00:00", value = "5", station = 23, indicator = OieIndicator.BIRCH.id)
    }

    private class GatedApi : OieApiService {
        val calls = mutableListOf<String>()
        var cancelled = 0
        var gate = CompletableDeferred<List<OieMeasurementDto>>()

        override suspend fun getOieData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<OieMeasurementDto> {
            calls += "$indicators|$range|$stations"
            val answer = gate
            try {
                return answer.await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled++
                throw e
            }
        }
    }

    private data class OhuseireLikeApi(
        val lastRealDay: String,
        val zeroDays: Set<String> = emptySet(),
        val failLive: Boolean = false
    ) : OieApiService {
        val calls = mutableListOf<String>()

        override suspend fun getOieData(
            indicators: String,
            range: String,
            resolution: String,
            stations: String,
            type: String
        ): List<OieMeasurementDto> {
            calls += "$indicators|$range|$stations"
            val (start, end) = range.split(",").map { checkNotNull(DateUtils.displayToIso(it)) { "range bound not dd.MM.yyyy: $it" } }
            val archive = start < DateUtils.addDays(TODAY, -14)
            if (!archive && failLive) throw IOException("live form down")
            val ids = indicators.split(",").map { it.toInt() }
            return DateUtils.generateDateSequence(start, end).toList().flatMap { day ->
                val real = day <= lastRealDay
                if (!real && !archive) return@flatMap emptyList()
                ids.mapIndexed { i, indicator ->
                    OieMeasurementDto(
                        id = if (archive) null else day.hashCode() + i,
                        measured = "$day 0${i + 1}:00:00",
                        value = if (!real || day in zeroDays || indicator != OieIndicator.ALTERNARIA.id) "0" else "3",
                        station = stations.toInt(),
                        indicator = indicator
                    )
                }
            }
        }

        companion object {
            const val TODAY = "2026-10-07"
        }
    }

    private class NoForecast : IOieForecastRepository {
        override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? = null
    }

    private class NoEvidence : IEffectivenessEvidenceRepository {
        override suspend fun getEvidenceInRange(startDate: String, endDate: String, target: PersonTarget) =
            Result.Success(EffectivenessEvidence(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))
    }
}
