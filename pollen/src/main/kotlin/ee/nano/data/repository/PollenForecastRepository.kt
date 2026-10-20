package ee.nano.data.repository

import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

class ForecastTimeoutException(locationId: String, timeout: Duration) :
    IOException("Open-Meteo forecast for $locationId timed out after ${timeout.toMillis()} ms")

class PollenForecastRepository(
    private val fetch: suspend (locationId: String) -> PollenForecastSnapshot?,
    private val clock: IClock,
    private val scope: CoroutineScope,
    private val fetchTimeout: Duration = FETCH_TIMEOUT
) : IPollenForecastRepository {

    init {
        require(!fetchTimeout.isNegative && !fetchTimeout.isZero) { "fetchTimeout must be positive: $fetchTimeout" }
    }

    constructor(dataSource: OpenMeteoRemoteDataSource, clock: IClock, scope: CoroutineScope) :
        this(dataSource::getLatestForecast, clock, scope)

    private class Entry(val day: String, val startedAt: Instant, val sequence: Long, val snapshot: PollenForecastSnapshot)

    private val fetchSequence = AtomicLong()

    private val entries = ConcurrentHashMap<String, Entry>()
    private val inFlight = ConcurrentHashMap<String, Deferred<PollenForecastSnapshot?>>()

    override suspend fun getLatestForecast(locationId: String): PollenForecastSnapshot? {
        freshSnapshot(locationId)?.let { return it }
        var created: Deferred<PollenForecastSnapshot?>? = null
        val request = inFlight.computeIfAbsent(locationId) {
            scope.async(start = CoroutineStart.LAZY) { load(locationId) }.also { created = it }
        }
        created?.let { deferred ->
            deferred.invokeOnCompletion { inFlight.remove(locationId, deferred) }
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
        entries.remove(locationId)
        inFlight.remove(locationId)
    }

    private suspend fun load(locationId: String): PollenForecastSnapshot? {
        freshSnapshot(locationId)?.let { return it }
        val startedAt = clock.nowInstant()
        val sequence = fetchSequence.incrementAndGet()
        val snapshot = fetchWithTimeout(locationId) ?: return null
        val entry = Entry(DateUtils.today(fixedClock(startedAt)), startedAt, sequence, snapshot)
        entries.merge(locationId, entry) { old, new -> if (new.sequence < old.sequence) old else new }
        return snapshot
    }

    private suspend fun fetchWithTimeout(locationId: String): PollenForecastSnapshot? {
        val result = withTimeoutOrNull(fetchTimeout.toMillis()) { Fetched(fetch(locationId)) }
            ?: throw ForecastTimeoutException(locationId, fetchTimeout)
        return result.snapshot
    }

    private class Fetched(val snapshot: PollenForecastSnapshot?)

    private fun freshSnapshot(locationId: String): PollenForecastSnapshot? {
        val now = clock.nowInstant()
        return entries[locationId]?.takeIf { it.isFreshAt(now) }?.snapshot
    }

    private fun Entry.isFreshAt(now: Instant): Boolean =
        day == DateUtils.today(fixedClock(now)) && !now.isBefore(startedAt) && Duration.between(startedAt, now) < MAX_AGE

    private fun fixedClock(at: Instant) = object : IClock {
        override fun nowInstant(): Instant = at
    }

    companion object {
        val MAX_AGE: Duration = Duration.ofMinutes(30)

        val FETCH_TIMEOUT: Duration = Duration.ofSeconds(20)
    }
}
