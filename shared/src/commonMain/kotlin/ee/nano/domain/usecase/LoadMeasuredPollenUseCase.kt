package ee.nano.domain.usecase

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.lastMeasuredDay
import ee.nano.domain.repository.IPollenRepository
import ee.nano.util.DateUtils
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LoadMeasuredPollenUseCase(
    private val repository: IPollenRepository,
    private val today: () -> String
) {

    fun currentDay(): String = today()

    private data class Key(val range: String, val station: PollenStation, val day: String)

    private class Answer(val key: Key, val rows: List<PollenMeasurement>, val generation: Long)

    private class Lock(val mutex: Mutex = Mutex(), var users: Int = 0)

    private val guard = SynchronizedObject()
    private val locks = mutableMapOf<Key, Lock>()
    private val kept = ArrayDeque<Answer>()
    private var generation = 0L

    suspend operator fun invoke(range: String, station: PollenStation, refresh: Boolean = false): List<PollenMeasurement> =
        load(Key(range, station, today()), refresh)

    suspend fun period(
        preset: DateRangePreset,
        custom: Pair<String, String>?,
        station: PollenStation,
        refresh: Boolean = false
    ): List<PollenMeasurement> = load(keyOf(preset, custom, station), refresh)

    private fun keyOf(preset: DateRangePreset, custom: Pair<String, String>?, station: PollenStation): Key {
        val day = today()
        return Key(rangeOf(preset, custom, day), station, day)
    }

    suspend fun latestMeasuredDay(preset: DateRangePreset, station: PollenStation, refresh: Boolean = false): String? {
        val key = keyOf(preset, null, station)
        return load(key, refresh).lastMeasuredDay(key.day)
    }

    fun keptLatestMeasuredDay(preset: DateRangePreset, station: PollenStation): String? {
        val key = keyOf(preset, null, station)
        return synchronized(guard) { kept.firstOrNull { it.key == key } }?.rows?.lastMeasuredDay(key.day)
    }

    private suspend fun load(key: Key, refresh: Boolean): List<PollenMeasurement> {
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
                    if (rows.none { it.fromSavedCopy }) kept.addFirst(Answer(key, rows, ++generation))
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

    private suspend fun fetch(key: Key, refresh: Boolean): List<PollenMeasurement> =
        if (refresh) repository.getPollenDataFresh(key.range, key.station) else repository.getPollenData(key.range, key.station)
}
