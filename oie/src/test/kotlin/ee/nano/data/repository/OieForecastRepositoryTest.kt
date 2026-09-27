package ee.nano.data.repository

import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.util.IClock
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.time.Duration
import java.time.Instant

class OieForecastRepositoryTest {

    private class SettableClock(var now: Instant) : IClock {
        override fun nowInstant(): Instant = now
    }

    private val snapshot = mockk<OieForecastSnapshot>()
    private val calls = mutableMapOf<String, Int>()

    private fun repository(clock: IClock, result: suspend (String) -> OieForecastSnapshot? = { snapshot }) =
        OieForecastRepository(fetch = { id -> calls[id] = (calls[id] ?: 0) + 1; result(id) }, clock = clock)

    private val tenAm = Instant.parse("2026-07-20T07:00:00Z")

    @Test
    fun `a reload the same day within 30 minutes reuses the snapshot`() = runBlocking {
        val clock = SettableClock(tenAm)
        val repo = repository(clock)

        repo.getLatestForecast("tallinn")
        clock.now = tenAm.plus(Duration.ofMinutes(5))
        assertSame(snapshot, repo.getLatestForecast("tallinn"))

        assertEquals(1, calls["tallinn"])
    }

    @Test
    fun `a snapshot older than 30 minutes is fetched again`() = runBlocking {
        val clock = SettableClock(tenAm)
        val repo = repository(clock)

        repo.getLatestForecast("tallinn")
        clock.now = tenAm.plus(Duration.ofMinutes(31))
        repo.getLatestForecast("tallinn")

        assertEquals(2, calls["tallinn"])
    }

    @Test
    fun `a snapshot never outlives its Tallinn day`() = runBlocking {
        val clock = SettableClock(Instant.parse("2026-07-20T20:50:00Z"))
        val repo = repository(clock)

        repo.getLatestForecast("tallinn")
        clock.now = Instant.parse("2026-07-20T21:05:00Z")
        repo.getLatestForecast("tallinn")

        assertEquals(2, calls["tallinn"])
    }

    @Test
    fun `locations are cached separately`() = runBlocking {
        val repo = repository(SettableClock(tenAm))

        repo.getLatestForecast("tallinn")
        repo.getLatestForecast("tartu")
        repo.getLatestForecast("tartu")

        assertEquals(mapOf("tallinn" to 1, "tartu" to 1), calls)
    }

    @Test
    fun `concurrent requests for one city share one fetch`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val repo = repository(SettableClock(tenAm)) { gate.await(); snapshot }

        val results = (1..3).map { async(start = CoroutineStart.UNDISPATCHED) { repo.getLatestForecast("tartu") } }
        assertEquals(1, calls["tartu"])
        gate.complete(Unit)

        results.awaitAll().forEach { assertSame(snapshot, it) }
        assertEquals(1, calls["tartu"])
    }

    @Test
    fun `failures and empty results are not cached`() = runBlocking {
        var offline = true
        val repo = repository(SettableClock(tenAm)) { if (offline) throw IllegalStateException("offline") else null }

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
    fun `the refresh button bypasses the cache`() = runBlocking {
        val repo = repository(SettableClock(tenAm))

        repo.getLatestForecast("tallinn")
        repo.invalidate("tallinn")
        repo.getLatestForecast("tallinn")

        assertEquals(2, calls["tallinn"])
    }
}
