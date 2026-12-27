package ee.nano.data.local

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SavedPollenMeasurement
import ee.nano.util.AppLog
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException

internal object MeasuredPollenSeed {

    private const val FIELDS = 4
    private const val DATE = 0
    private const val STATION = 1
    private const val INDICATOR = 2
    private const val VALUE = 3

    fun parse(chunks: List<String>, savedAt: Long): List<SavedPollenMeasurement> =
        chunks.asSequence()
            .flatMap { it.lineSequence() }
            .filter { it.isNotBlank() }
            .mapNotNull { row(it.trim(), savedAt) }
            .distinctBy { Triple(it.station, it.indicator, it.date) }
            .toList()

    private fun row(line: String, savedAt: Long): SavedPollenMeasurement? {
        val fields = line.split(",").takeIf { it.size == FIELDS }
        val date = fields?.get(DATE)?.takeIf { isIsoDay(it) }
        val station = fields?.get(STATION)?.toIntOrNull()?.let { PollenStation.fromId(it) }
        val indicator = fields?.get(INDICATOR)?.toIntOrNull()?.let { PollenIndicator.fromId(it) }
        val value = fields?.get(VALUE)?.takeIf { text -> text.toDoubleOrNull()?.let { it.isFinite() && it >= 0.0 } == true }
        return if (date == null || station == null || indicator == null || value == null) null else
            SavedPollenMeasurement(station.id, indicator.id, date, "$date 00:00:00", value, remoteId = null, savedAt = savedAt)
    }

    private fun isIsoDay(text: String): Boolean = try {
        LocalDate.parse(text)
        true
    } catch (_: IllegalArgumentException) {
        false
    }
}

class SeededMeasuredPollenCache internal constructor(
    private val savedCopy: MeasuredPollenCache,
    private val dao: MeasuredPollenDao,
    private val clock: IClock,
    private val parsing: CoroutineDispatcher,
    private val seed: List<String>
) : MeasuredPollenCache {

    constructor(savedCopy: MeasuredPollenCache, dao: MeasuredPollenDao, clock: IClock, parsing: CoroutineDispatcher) :
        this(savedCopy, dao, clock, parsing, MeasuredPollenSeedData.chunks)

    private val adding = Mutex()

    @Volatile private var added = seed.isEmpty()

    override suspend fun save(rows: List<PollenMeasurement>) {
        addSeed()
        savedCopy.save(rows)
    }

    override suspend fun read(station: PollenStation, indicators: List<Int>, startIso: String, endIso: String): List<PollenMeasurement> {
        addSeed()
        return savedCopy.read(station, indicators, startIso, endIso)
    }

    private suspend fun addSeed() {
        if (added) return
        adding.withLock {
            if (added) return
            try {
                val rows = withContext(parsing) { MeasuredPollenSeed.parse(seed, clock.nowMillis()) }
                val new = dao.addMissingMeasuredPollen(rows).count { it != NOT_ADDED }
                AppLog.i(TAG) { "Measured pollen seed: $new of ${rows.size} values were missing and were added" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "The measured pollen seed could not be added", e)
            }
            added = true
        }
    }

    private companion object {
        const val TAG = "MeasuredPollenSeed"

        const val NOT_ADDED = -1L
    }
}
