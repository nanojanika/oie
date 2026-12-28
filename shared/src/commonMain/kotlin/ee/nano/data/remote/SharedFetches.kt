package ee.nano.data.remote

import ee.nano.util.IClock
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal data class SharedFetchLimits(val timeout: Duration, val maxEntries: Int, val window: Duration = SharedFetches.WINDOW) {
    init {
        require(!window.isNegative() && window != Duration.ZERO) { "window must be positive: $window" }
        require(!timeout.isNegative() && timeout != Duration.ZERO) { "timeout must be positive: $timeout" }
        require(maxEntries > 0) { "maxEntries must be positive: $maxEntries" }
    }
}

internal class SharedFetchTimeoutException(timeout: Duration) : IOException("No answer within ${timeout.inWholeMilliseconds} ms")

internal class SharedFetches<K : Any, V : Any>(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val clock: IClock,
    private val limits: SharedFetchLimits,
    private val failure: (Throwable) -> Exception,
    private val keep: (V) -> Boolean = { true }
) {

    class Served<V>(val value: V, val kept: Boolean)

    private class Flight<V>(val sequence: Long) {
        val answer = CompletableDeferred<V>()
        var job: Job? = null
        var users = 0
        var abandoned = false
    }

    private class Entry<V>(val arrivedAt: Instant, val sequence: Long, val value: V)

    private val lock = SynchronizedObject()
    private var sequence = 0L

    private val entries = LinkedHashMap<K, Entry<V>>()
    private val flights = HashMap<K, Flight<V>>()

    suspend fun get(key: K, fresh: Boolean = false, fetch: suspend () -> V): Served<V> {
        val now = clock.nowInstant()
        var created = false
        val flight = synchronized(lock) {
            if (!fresh) entries[key]?.takeIf { it.isFreshAt(now) }?.let { return Served(it.value, kept = true) }
            val joined = if (fresh) null else flights[key]
            val current = joined ?: Flight<V>(++sequence).also {
                flights[key] = it
                created = true
            }
            current.also { it.users++ }
        }
        if (created) start(key, flight, fetch)
        try {
            return Served(flight.answer.await(), kept = false)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw failure(e)
        } catch (e: Exception) {
            throw failure(e)
        } finally {
            leave(key, flight)
        }
    }

    private fun start(key: K, flight: Flight<V>, fetch: suspend () -> V) {
        val job = scope.launch(dispatcher, start = CoroutineStart.LAZY) {
            val outcome = try {
                Result.success(withTimeoutOrNull(limits.timeout.inWholeMilliseconds) { fetch() } ?: throw SharedFetchTimeoutException(limits.timeout))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            synchronized(lock) {
                flights.removeIfSame(key, flight)
                outcome.getOrNull()?.takeIf { !flight.abandoned }?.let { remember(key, flight.sequence, it) }
            }
            outcome.fold({ flight.answer.complete(it) }, { flight.answer.completeExceptionally(it) })
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) {
                synchronized(lock) { flights.removeIfSame(key, flight) }
                flight.answer.completeExceptionally(cause)
            }
        }
        synchronized(lock) { flight.job = job }
        job.start()
    }

    private fun leave(key: K, flight: Flight<V>) {
        val job = synchronized(lock) {
            flight.users--
            if (flight.users > 0 || flight.answer.isCompleted) return
            flight.abandoned = true
            flights.removeIfSame(key, flight)
            flight.job
        }
        job?.cancel()
    }

    private fun remember(key: K, sequence: Long, value: V) {
        val now = clock.nowInstant()
        val current = entries[key]
        if (current != null && current.sequence > sequence) return
        entries.values.removeAll { !it.isFreshAt(now) }
        entries.remove(key)
        if (!keep(value)) return
        entries[key] = Entry(now, sequence, value)
        while (entries.size > limits.maxEntries) entries.remove(entries.keys.first())
    }

    private fun Entry<V>.isFreshAt(now: Instant): Boolean =
        now >= arrivedAt && now - arrivedAt < limits.window

    private fun MutableMap<K, Flight<V>>.removeIfSame(key: K, value: Flight<V>) {
        if (this[key] === value) remove(key)
    }

    companion object {
        val WINDOW: Duration = 30.seconds
    }
}
