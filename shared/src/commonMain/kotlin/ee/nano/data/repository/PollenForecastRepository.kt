package ee.nano.data.repository

import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.io.IOException
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

class ForecastTimeoutException(locationId: String, timeout: Duration) :
    IOException("Open-Meteo forecast for $locationId timed out after ${timeout.inWholeMilliseconds} ms")

@OptIn(ExperimentalAtomicApi::class)
class PollenForecastRepository(
    private val fetch: suspend (locationId: String) -> PollenForecastSnapshot?,
    private val clock: IClock,
    private val scope: CoroutineScope,
    private val fetchTimeout: Duration = FETCH_TIMEOUT
) : IPollenForecastRepository {

    init {
        require(!fetchTimeout.isNegative() && fetchTimeout != Duration.ZERO) { "fetchTimeout must be positive: $fetchTimeout" }
    }

    constructor(dataSource: OpenMeteoRemoteDataSource, clock: IClock, scope: CoroutineScope) :
        this(dataSource::getLatestForecast, clock, scope)

    private class Entry(val day: String, val startedAt: Instant, val sequence: Long, val snapshot: PollenForecastSnapshot)

    private val fetchSequence = AtomicLong(0L)

    private val lock = SynchronizedObject()
    private val entries = HashMap<String, Entry>()
    private val inFlight = HashMap<String, Deferred<PollenForecastSnapshot?>>()

    override suspend fun getLatestForecast(locationId: String): PollenForecastSnapshot? {
        freshSnapshot(locationId)?.let { return it }
        var created: Deferred<PollenForecastSnapshot?>? = null
        val request = synchronized(lock) {
            inFlight[locationId]
                ?: scope.async(start = CoroutineStart.LAZY) { load(locationId) }.also {
                    inFlight[locationId] = it
                    created = it
                }
        }
        created?.let { deferred ->
            deferred.invokeOnCompletion {
                synchronized(lock) { if (inFlight[locationId] === deferred) inFlight.remove(locationId) }
            }
            deferred.start()
        }
        return try {
            request.await()
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw IOException("Open-Meteo forecast for $locationId was cancelled", e)
        }
    }

    override fun invalidate(locationId: String) {
        synchronized(lock) {
            entries.remove(locationId)
            inFlight.remove(locationId)
        }
    }

    private suspend fun load(locationId: String): PollenForecastSnapshot? {
        freshSnapshot(locationId)?.let { return it }
        val startedAt = clock.nowInstant()
        val sequence = fetchSequence.incrementAndFetch()
        val snapshot = fetchWithTimeout(locationId) ?: return null
        val entry = Entry(DateUtils.today(fixedClock(startedAt)), startedAt, sequence, snapshot)
        synchronized(lock) {
            val old = entries[locationId]
            entries[locationId] = if (old != null && entry.sequence < old.sequence) old else entry
        }
        return snapshot
    }

    private suspend fun fetchWithTimeout(locationId: String): PollenForecastSnapshot? {
        val result = withTimeoutOrNull(fetchTimeout.inWholeMilliseconds) { Fetched(fetch(locationId)) }
            ?: throw ForecastTimeoutException(locationId, fetchTimeout)
        return result.snapshot
    }

    private class Fetched(val snapshot: PollenForecastSnapshot?)

    private fun freshSnapshot(locationId: String): PollenForecastSnapshot? {
        val now = clock.nowInstant()
        return synchronized(lock) { entries[locationId] }?.takeIf { it.isFreshAt(now) }?.snapshot
    }

    private fun Entry.isFreshAt(now: Instant): Boolean =
        day == DateUtils.today(fixedClock(now)) && now >= startedAt && now - startedAt < MAX_AGE

    private fun fixedClock(at: Instant) = object : IClock {
        override fun nowInstant(): Instant = at
    }

    companion object {
        val MAX_AGE: Duration = 30.minutes

        val FETCH_TIMEOUT: Duration = 20.seconds
    }
}
