package ee.nano.domain.usecase

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.lastMeasuredDay
import ee.nano.domain.repository.IOieRepository
import ee.nano.util.DateUtils
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LoadMeasuredOieUseCase(
    private val repository: IOieRepository,
    private val today: () -> String = DateUtils::today
) {

    fun currentDay(): String = today()

    private data class Key(val range: String, val station: OieStation, val day: String)

    private class Answer(val key: Key, val rows: List<OieMeasurement>, val generation: Long)

    private class Lock(val mutex: Mutex = Mutex(), var users: Int = 0)

    private val guard = Any()
    private val locks = mutableMapOf<Key, Lock>()
    private val kept = ArrayDeque<Answer>()
    private var generation = 0L

    suspend operator fun invoke(range: String, station: OieStation, refresh: Boolean = false): List<OieMeasurement> =
        load(Key(range, station, today()), refresh)

    suspend fun period(
        preset: DateRangePreset,
        custom: Pair<String, String>?,
        station: OieStation,
        refresh: Boolean = false
    ): List<OieMeasurement> = load(keyOf(preset, custom, station), refresh)

    private fun keyOf(preset: DateRangePreset, custom: Pair<String, String>?, station: OieStation): Key {
        val day = today()
        return Key(rangeOf(preset, custom, day), station, day)
    }

    suspend fun latestMeasuredDay(preset: DateRangePreset, station: OieStation, refresh: Boolean = false): String? {
        val key = keyOf(preset, null, station)
        return load(key, refresh).lastMeasuredDay(key.day)
    }

    fun keptLatestMeasuredDay(preset: DateRangePreset, station: OieStation): String? {
        val key = keyOf(preset, null, station)
        return synchronized(guard) { kept.firstOrNull { it.key == key } }?.rows?.lastMeasuredDay(key.day)
    }

    private suspend fun load(key: Key, refresh: Boolean): List<OieMeasurement> {
        val (askedAt, lock) = synchronized(guard) {
            generation to locks.getOrPut(key) { Lock() }.also { it.users++ }
        }
        try {
            return lock.mutex.withLock {
                val answer = synchronized(guard) {
                    kept.firstOrNull { it.key == key }?.takeIf { !refresh || it.generation > askedAt }?.also {
                        kept.remove(it)
                        kept.addFirst(it)
                    }
                }
                if (answer != null) return@withLock answer.rows
                val rows = fetch(key, refresh).filterNot { it.isForecast }
                synchronized(guard) {
                    kept.removeAll { it.key == key }
                    kept.addFirst(Answer(key, rows, ++generation))
                    while (kept.size > KEPT_ANSWERS) kept.removeLast()
                }
                rows
            }
        } finally {
            synchronized(guard) {
                lock.users--
                locks.entries.removeAll { (k, l) -> l.users == 0 && kept.none { it.key == k } }
            }
        }
    }

    companion object {
        const val KEPT_ANSWERS = 2

        const val LAGGING_STATION_BUFFER_DAYS = 14

        fun rangeOf(preset: DateRangePreset, custom: Pair<String, String>?, today: String): String =
            if (custom != null) "${DateUtils.isoToApiFormat(custom.first)},${DateUtils.isoToApiFormat(custom.second)}"
            else preset.toRange(today, extraDays = LAGGING_STATION_BUFFER_DAYS)
    }

    private suspend fun fetch(key: Key, refresh: Boolean): List<OieMeasurement> =
        if (refresh) repository.getOieDataFresh(key.range, key.station) else repository.getOieData(key.range, key.station)
}
