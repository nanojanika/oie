package ee.nano.data.repository

import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class OieForecastRepository(
    private val fetch: suspend (locationId: String) -> OieForecastSnapshot?,
    private val clock: IClock = DefaultClock()
) : IOieForecastRepository {

    constructor(dataSource: OpenMeteoRemoteDataSource, clock: IClock = DefaultClock()) :
        this(dataSource::getLatestForecast, clock)

    private class Entry(val day: String, val fetchedAt: Instant, val snapshot: OieForecastSnapshot)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? =
        locks.getOrPut(locationId) { Mutex() }.withLock {
            val now = clock.nowInstant()
            entries[locationId]?.takeIf { it.isFreshAt(now) }?.let { return@withLock it.snapshot }
            val snapshot = fetch(locationId) ?: return@withLock null
            val fetchedAt = clock.nowInstant()
            entries[locationId] = Entry(DateUtils.today(fixedClock(fetchedAt)), fetchedAt, snapshot)
            snapshot
        }

    override fun invalidate(locationId: String) {
        entries.remove(locationId)
    }

    private fun Entry.isFreshAt(now: Instant): Boolean =
        day == DateUtils.today(fixedClock(now)) && !now.isBefore(fetchedAt) && Duration.between(fetchedAt, now) < MAX_AGE

    private fun fixedClock(at: Instant) = object : IClock {
        override fun nowInstant(): Instant = at
    }

    companion object {
        val MAX_AGE: Duration = Duration.ofMinutes(30)
    }
}
