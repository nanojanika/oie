package ee.nano.data.remote

import ee.nano.data.local.MeasuredPollenYearFillSetup
import ee.nano.data.local.YearFillMark
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal class MeasuredPollenYearFill(
    private val setup: MeasuredPollenYearFillSetup,
    private val clock: IClock,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val fetch: suspend (station: PollenStation, startIso: String, endIso: String) -> List<PollenMeasurement>
) {
    private val running = Mutex()

    private val indicators = PollenRepository.MEASURED_INDICATORS.split(",").map { it.trim().toInt() }

    @Volatile private var pausedUntil: Instant? = null

    fun request() {
        if (running.isLocked || isPaused()) return
        scope.launch(dispatcher) {
            if (!running.tryLock()) return@launch
            try {
                delay(START_DELAY)
                if (!isPaused()) fillYear()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pausedUntil = clock.nowInstant() + RETRY_PAUSE
                AppLog.w(TAG, "Measured pollen of the year could not be saved; trying again later", e)
            } finally {
                running.unlock()
            }
        }
    }

    private fun isPaused(): Boolean = pausedUntil?.let { clock.nowInstant() < it } == true

    private suspend fun fillYear() {
        val today = DateUtils.today(clock)
        val start = fillStart(today)
        val used = setup.stations.since(start).sortedBy { it.id }
        val stations = if (setup.everyStation) used + PollenStation.entries.filterNot { it in used } else used
        stations.forEach { station ->
            currentCoroutineContext().ensureActive()
            fill(station, start, today)
        }
    }

    private suspend fun fillStart(today: String): String {
        val thisYear = today.take(YEAR_LENGTH)
        val firstYear = setup.stations.firstRecordDay()
            ?.take(YEAR_LENGTH)
            ?.takeIf { YEAR.matches(it) && it >= FIRST_FILL_YEAR && it < thisYear }
            ?: thisYear
        return "$firstYear-01-01"
    }

    private suspend fun fill(station: PollenStation, start: String, today: String) {
        val mark = setup.ledger.read(station)
        if (mark?.filledOn == today) return
        val saved = setup.savedCopy.read(station, indicators, start, today)
        val settled = mark?.takeIf { it.settledFrom <= start }?.settledThrough
            ?.takeIf { through -> through >= start && saved.any { it.date <= through } }
        val completeDays = saved.groupBy { it.date }
            .filterValues { rows -> rows.mapTo(HashSet()) { it.indicator }.containsAll(indicators) }
            .keys
        val missing = days(from = settled?.let { DateUtils.nextDay(it) } ?: start, through = today)
            .filterNot { it in completeDays }
        val fetched = missing.groupBy { it.take(YEAR_LENGTH) }.values.flatMap { year ->
            currentCoroutineContext().ensureActive()
            fetch(station, year.first(), year.last())
        }
        val lastPublished = (saved + fetched).filter { it.date < today }.maxOfOrNull { it.date }
        val settledNow = lastPublished?.let { minOf(it, DateUtils.addDays(today, -PollenRepository.LIVE_WINDOW_DAYS)) }
        val settledThrough = listOfNotNull(settled, settledNow).maxOrNull().orEmpty()
        setup.ledger.write(station, YearFillMark(filledOn = today, settledThrough = settledThrough, settledFrom = start))
        AppLog.i(TAG) { "Measured pollen saved for station ${station.id}: ${missing.firstOrNull()}..${missing.lastOrNull()}" }
    }

    private fun days(from: String, through: String): List<String> =
        generateSequence(from) { DateUtils.nextDay(it) }.takeWhile { it <= through }.toList()

    companion object {
        private const val TAG = "MeasuredPollenYearFill"

        private const val YEAR_LENGTH = 4

        private const val FIRST_FILL_YEAR = "2000"

        private val YEAR = Regex("\\d{4}")

        val START_DELAY: Duration = 5.seconds

        val RETRY_PAUSE: Duration = 1.hours
    }
}
