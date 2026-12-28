package ee.nano.domain.usecase

import ee.nano.domain.enum.DateRangePreset
import ee.nano.util.DateUtils
import ee.nano.testsupport.today
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.repository.IPollenRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LoadMeasuredPollenUseCaseTest {

    private class CountingRepository(var failNext: Boolean = false, val gate: CompletableDeferred<Unit>? = null) : IPollenRepository {
        val calls = mutableListOf<Pair<String, PollenStation>>()
        override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> {
            calls += range to station
            gate?.await()
            if (failNext) {
                failNext = false
                error("offline")
            }
            return listOf(
                PollenMeasurement(measured = "2026-05-03 00:00:00", value = "5", station = station.id, indicator = 44),
                PollenMeasurement(measured = "2026-05-04 00:00:00", value = "9", station = station.id, indicator = 44, isForecast = true)
            )
        }
        override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation) = getPollenData(range, station)
        override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) = getPollenData("", station)
    }

    @Test
    fun `the same period and city is asked once - a refresh or another key asks again - and forecast rows are dropped`() = runTest {
        val repository = CountingRepository()
        val load = LoadMeasuredPollenUseCase(repository) { DateUtils.today() }

        val first = load(RANGE, PollenStation.TALLINN)
        load(RANGE, PollenStation.TALLINN)
        assertEquals(1, repository.calls.size)
        assertTrue(first.none { it.isForecast }, "no forecast rows")

        load(RANGE, PollenStation.TALLINN, refresh = true)
        load(RANGE, PollenStation.TARTU)
        load("01.08.2026,20.08.2026", PollenStation.TARTU)
        assertEquals(4, repository.calls.size)
    }

    @Test
    fun `a failure is never kept`() = runTest {
        val repository = CountingRepository(failNext = true)
        val load = LoadMeasuredPollenUseCase(repository) { DateUtils.today() }

        val _ = runCatching { load(RANGE, PollenStation.TALLINN) }
        assertEquals(1, load(RANGE, PollenStation.TALLINN).size)
        assertEquals(2, repository.calls.size)
    }

    @Test
    fun `a second caller for the same key waits for the first answer instead of asking again`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = CountingRepository(gate = gate)
        val load = LoadMeasuredPollenUseCase(repository) { DateUtils.today() }

        val a = async { load(RANGE, PollenStation.TALLINN) }
        val b = async { load(RANGE, PollenStation.TALLINN) }
        advanceUntilIdle()
        gate.complete(Unit)

        assertEquals(a.await(), b.await())
        assertEquals(1, repository.calls.size)
    }

    @Test
    fun `another city never waits behind a slow request - and a refresh asked meanwhile reuses the answer that arrives`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slowTallinn = object : IPollenRepository by CountingRepository() {
            val calls = mutableListOf<PollenStation>()
            override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> {
                calls += station
                if (station == PollenStation.TALLINN) gate.await()
                return emptyList()
            }
        }
        val load = LoadMeasuredPollenUseCase(slowTallinn) { DateUtils.today() }

        val first = async { load(RANGE, PollenStation.TALLINN) }
        val refresh = async { load(RANGE, PollenStation.TALLINN, refresh = true) }
        advanceUntilIdle()
        assertEquals(emptyList<PollenMeasurement>(), load(RANGE, PollenStation.TARTU))
        assertEquals(listOf(PollenStation.TALLINN, PollenStation.TARTU), slowTallinn.calls, "Tartu went ahead while Tallinn waited")

        gate.complete(Unit)
        first.await()
        refresh.await()
        assertEquals(2, slowTallinn.calls.size, "the refresh reused the answer that arrived after it was asked for")
    }

    @Test
    fun `a new day asks afresh for the same range`() = runTest {
        val repository = CountingRepository()
        var day = "2026-05-04"
        val load = LoadMeasuredPollenUseCase(repository) { day }

        load(RANGE, PollenStation.TALLINN)
        day = "2026-05-05"
        load(RANGE, PollenStation.TALLINN)

        assertEquals(2, repository.calls.size)
    }

    @Test
    fun `the window and a custom range are both kept and a newer custom range pushes out the older one`() = runTest {
        val repository = CountingRepository()
        val load = LoadMeasuredPollenUseCase(repository) { DAY }
        val window = LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_7, null, DAY)

        load(window, PollenStation.TALLINN)
        load(RANGE, PollenStation.TALLINN)
        load(window, PollenStation.TALLINN)
        load(RANGE, PollenStation.TALLINN)
        assertEquals(2, repository.calls.size)

        load(window, PollenStation.TALLINN)
        load("01.08.2026,20.08.2026", PollenStation.TALLINN)
        load(window, PollenStation.TALLINN)
        assertEquals(3, repository.calls.size, "the window, used last, outlived the older custom range")
        load(RANGE, PollenStation.TALLINN)
        assertEquals(4, repository.calls.size)
    }

    @Test
    fun `the latest measured day is read from the preset window - forecast rows aside`() = runTest {
        val repository = CountingRepository()
        val load = LoadMeasuredPollenUseCase(repository) { "2026-05-05" }

        assertEquals("2026-05-03", load.latestMeasuredDay(DateRangePreset.DAYS_30, PollenStation.TARTU))
        assertEquals(listOf("22.03.2026,05.05.2026" to PollenStation.TARTU), repository.calls)
    }

    @Test
    fun `a kept window answers without asking - and a load across midnight is judged on the day it was asked for`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = object : IPollenRepository by CountingRepository() {
            override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> {
                gate.await()
                return listOf(
                    PollenMeasurement(measured = "2026-05-03 00:00:00", value = "5", station = station.id, indicator = 44),
                    PollenMeasurement(measured = "2026-05-04 00:00:00", value = "Ei tuvastatud", station = station.id, indicator = 44)
                )
            }
        }
        var day = "2026-05-04"
        val load = LoadMeasuredPollenUseCase(repository) { day }
        assertEquals(null, load.keptLatestMeasuredDay(DateRangePreset.DAYS_7, PollenStation.TALLINN))

        val latest = async { load.latestMeasuredDay(DateRangePreset.DAYS_7, PollenStation.TALLINN) }
        advanceUntilIdle()
        day = "2026-05-05"
        gate.complete(Unit)
        assertEquals("2026-05-03", latest.await(), "today's placeholder is not a measurement")

        day = "2026-05-04"
        assertEquals("2026-05-03", load.keptLatestMeasuredDay(DateRangePreset.DAYS_7, PollenStation.TALLINN))
    }

    @Test
    fun `the range is the custom one or the preset ending on the given day with the lagging-station buffer`() {
        assertEquals("01.08.2026,20.08.2026", LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_7, "2026-08-01" to "2026-08-20", DAY))
        assertEquals("22.03.2026,05.05.2026", LoadMeasuredPollenUseCase.rangeOf(DateRangePreset.DAYS_30, null, "2026-05-05"))
    }

    @Test
    fun `a preset period asks for the window ending on the use case's day and a custom range as chosen`() = runTest {
        val repository = CountingRepository()
        val load = LoadMeasuredPollenUseCase(repository) { "2026-05-10" }

        load.period(DateRangePreset.DAYS_7, null, PollenStation.TALLINN)
        load.period(DateRangePreset.DAYS_7, "2026-05-01" to "2026-05-04", PollenStation.TALLINN)

        assertEquals(listOf("19.04.2026,10.05.2026", "01.05.2026,04.05.2026"), repository.calls.map { it.first })
    }

    private companion object {
        const val RANGE = "01.05.2026,04.05.2026"
        const val DAY = "2026-05-04"
    }
}
