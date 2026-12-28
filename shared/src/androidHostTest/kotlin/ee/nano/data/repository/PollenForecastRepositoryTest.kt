package ee.nano.data.repository

import ee.nano.testsupport.TestClock
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.util.IClock
import io.mockk.mockk
import kotlinx.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.cancel
import kotlinx.coroutines.yield
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class PollenForecastRepositoryTest {

    private val snapshot = mockk<PollenForecastSnapshot>()
    private val calls = ConcurrentHashMap<String, Int>()

    private fun repository(
        clock: IClock,
        timeout: Duration = PollenForecastRepository.FETCH_TIMEOUT,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        result: suspend (String) -> PollenForecastSnapshot? = { snapshot }
    ) = PollenForecastRepository(
        fetch = { id ->
            calls.merge(id, 1, Int::plus)
            result(id)
        },
        clock = clock,
        scope = scope,
        fetchTimeout = timeout
    )

    private val tenAm = Instant.parse("2026-07-20T07:00:00Z")

    @Test
    fun `a reload the same day within 30 minutes reuses the snapshot`() = runBlocking {
        val clock = TestClock(tenAm)
        val repo = repository(clock)

        repo.getLatestForecast("tallinn")
        clock.now = tenAm + 5.minutes
        assertSame(snapshot, repo.getLatestForecast("tallinn"))

        assertEquals(1, calls["tallinn"])
    }

    @Test
    fun `a snapshot older than 30 minutes is fetched again`() = runBlocking {
        val clock = TestClock(tenAm)
        val repo = repository(clock)

        repo.getLatestForecast("tallinn")
        clock.now = tenAm + 31.minutes
        repo.getLatestForecast("tallinn")

        assertEquals(2, calls["tallinn"])
    }

    @Test
    fun `a snapshot never outlives its Tallinn day`() = runBlocking {
        val tallinn2350 = Instant.parse("2026-07-20T20:50:00Z")
        val tallinn0005NextDay = Instant.parse("2026-07-20T21:05:00Z")
        val clock = TestClock(tallinn2350)
        val repo = repository(clock)

        repo.getLatestForecast("tallinn")
        clock.now = tallinn0005NextDay
        repo.getLatestForecast("tallinn")

        assertEquals(2, calls["tallinn"])
    }

    @Test
    fun `locations are cached separately`() = runBlocking {
        val repo = repository(TestClock(tenAm))

        repo.getLatestForecast("tallinn")
        repo.getLatestForecast("tartu")
        repo.getLatestForecast("tartu")

        assertEquals(mapOf("tallinn" to 1, "tartu" to 1), calls.toMap())
    }

    @Test
    fun `concurrent requests for one city share one fetch`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val repo = repository(TestClock(tenAm)) {
            gate.await()
            snapshot
        }

        val results = (1..3).map { async(start = UNDISPATCHED) { repo.getLatestForecast("tartu") } }
        assertEquals(1, calls["tartu"])
        gate.complete(Unit)

        results.awaitAll().forEach { assertSame(snapshot, it) }
        assertEquals(1, calls["tartu"])
    }

    @Test
    fun `failures and empty results are not cached`() = runBlocking {
        var offline = true
        val repo = repository(TestClock(tenAm)) { if (offline) throw IllegalStateException("offline") else null }

        try {
            repo.getLatestForecast("parnu")
            fail("the failure must propagate")
        } catch (expected: IllegalStateException) {
        }
        offline = false
        assertNull(repo.getLatestForecast("parnu"))
        assertNull(repo.getLatestForecast("parnu"))

        assertEquals(3, calls["parnu"])
    }

    @Test
    fun `callers queued behind a failing fetch share its failure, and the next call retries`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val repo = repository(TestClock(tenAm)) {
            gate.await()
            throw IOException("offline")
        }

        val results = (1..3).map {
            async(start = UNDISPATCHED) { runCatching { repo.getLatestForecast("tartu") } }
        }
        gate.complete(Unit)

        results.awaitAll().forEach { result ->
            assertTrue(result.exceptionOrNull() is IOException)
            assertEquals("offline", result.exceptionOrNull()?.message)
        }
        assertEquals(1, calls["tartu"])

        assertTrue(runCatching { repo.getLatestForecast("tartu") }.isFailure)
        assertEquals(2, calls["tartu"])
    }

    @Test
    fun `a stalled fetch fails every queued caller once after the timeout, not as a cancellation`() = runBlocking {
        val repo = repository(TestClock(tenAm), timeout = 100.milliseconds) { awaitCancellation() }

        val results = (1..3).map {
            async(start = UNDISPATCHED) { runCatching { repo.getLatestForecast("johvi") } }
        }
        val failures = withTimeout(5.seconds) { results.awaitAll() }.map { it.exceptionOrNull() }

        failures.forEach { failure ->
            assertTrue("expected a timeout, got $failure", failure is ForecastTimeoutException)
            assertFalse(failure is CancellationException)
        }
        assertEquals(1, calls["johvi"])

        assertTrue(runCatching { repo.getLatestForecast("johvi") }.exceptionOrNull() is ForecastTimeoutException)
        assertEquals(2, calls["johvi"])
    }

    @Test
    fun `a cancelled caller does not cancel the shared fetch for the others`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val repo = repository(TestClock(tenAm)) {
            gate.await()
            snapshot
        }

        val cancelled = launch(start = UNDISPATCHED) { repo.getLatestForecast("kuressaare") }
        val waiting = async(start = UNDISPATCHED) { repo.getLatestForecast("kuressaare") }
        cancelled.cancelAndJoin()
        gate.complete(Unit)

        assertSame(snapshot, waiting.await())
        assertEquals(1, calls["kuressaare"])
        assertSame(snapshot, repo.getLatestForecast("kuressaare"))
        assertEquals(1, calls["kuressaare"])
    }

    @Test
    fun `many callers on the IO dispatcher still share one fetch`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val repo = repository(TestClock(tenAm), scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
            gate.await()
            snapshot
        }

        val results = (1..50).map { async(Dispatchers.IO) { repo.getLatestForecast("parnu") } }
        withTimeout(5.seconds) { while (calls["parnu"] == null) yield() }
        gate.complete(Unit)

        results.awaitAll().forEach { assertSame(snapshot, it) }
        assertEquals(1, calls["parnu"])
    }

    @Test
    fun `refresh during a running fetch starts a new one`() = runBlocking {
        val gates = mutableListOf<CompletableDeferred<PollenForecastSnapshot>>()
        val repo = repository(TestClock(tenAm)) { CompletableDeferred<PollenForecastSnapshot>().also { gates += it }.await() }
        val newer = mockk<PollenForecastSnapshot>()

        val first = async(start = UNDISPATCHED) { repo.getLatestForecast("tallinn") }
        repo.invalidate("tallinn")
        val refreshed = async(start = UNDISPATCHED) { repo.getLatestForecast("tallinn") }
        assertEquals(2, calls["tallinn"])

        gates[1].complete(newer)
        gates[0].complete(snapshot)
        assertSame(snapshot, first.await())
        assertSame(newer, refreshed.await())
        assertSame(newer, repo.getLatestForecast("tallinn"))
        assertEquals(2, calls["tallinn"])
    }

    @Test
    fun `a cancelled fetch scope fails callers as an error and does not wedge the city`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        scope.cancel()
        val repo = repository(TestClock(tenAm), scope = scope)

        repeat(2) {
            val failure = runCatching { repo.getLatestForecast("tartu") }.exceptionOrNull()
            assertTrue("expected an IOException, got $failure", failure is IOException)
        }
        assertEquals(null, calls["tartu"])
    }

    @Test
    fun `a CancellationException from inside the fetch reaches callers as an error`() = runBlocking {
        val repo = repository(TestClock(tenAm)) { throw CancellationException("inner") }

        val failure = runCatching { repo.getLatestForecast("johvi") }.exceptionOrNull()

        assertTrue("expected an IOException, got $failure", failure is IOException)
        assertFalse(failure is ForecastTimeoutException)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a non-positive timeout is rejected`() {
        repository(TestClock(tenAm), timeout = Duration.ZERO)
    }

    @Test
    fun `the refresh button bypasses the cache`() = runBlocking {
        val repo = repository(TestClock(tenAm))

        repo.getLatestForecast("tallinn")
        repo.invalidate("tallinn")
        repo.getLatestForecast("tallinn")

        assertEquals(2, calls["tallinn"])
    }
}
