package ee.nano.data.remote

import ee.nano.util.AppLog
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.pluginOrNull
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class HttpClientFactoryTest {

    private val lock = SynchronizedObject()
    private val logged = mutableListOf<String>()

    private fun engine(seen: MutableList<HttpRequestData> = mutableListOf()) = MockEngine { request ->
        seen += request
        respond(RESPONSE_BODY, headers = headersOf(HttpHeaders.ContentType, "application/json"))
    }

    private fun recordHttpClientLog() {
        AppLog.debug = true
        AppLog.sink = AppLog.Sink { _, tag, message, _ -> synchronized(lock) { if (tag == HTTP_CLIENT_LOG_TAG) logged += message } }
    }

    private fun recorded(): List<String> = synchronized(lock) { logged.toList() }

    private suspend fun awaitLogged(done: (List<String>) -> Boolean): List<String> = withContext(Dispatchers.Default) {
        var lines = recorded()
        var polls = 0
        while (!done(lines) && polls < 250) {
            delay(20.milliseconds)
            polls++
            lines = recorded()
        }
        lines
    }

    @AfterTest
    fun tearDown() = AppLog.resetForTests()

    @Test
    fun `a debug client logs requests and responses through AppLog's debug channel`() = runTest {
        recordHttpClientLog()
        val client = buildHttpClient(engine(), debug = true)

        assertNotNull(client.pluginOrNull(Logging), "the debug client carries the Logging plugin")
        KtorPollenApiService(client).getPollenData(indicators = "48", range = "01.10.2026,01.10.2026")

        val lines = awaitLogged { lines -> lines.any { "BODY START" in it && RESPONSE_BODY in it } }
        assertTrue(lines.any { "REQUEST:" in it && "www.ohuseire.ee" in it }, "a request line reached AppLog; got $lines")
        val loggedLines = lines.flatMap { it.lines() }.map { it.trim() }
        assertTrue("BODY START" in loggedLines, "a BODY START line reached AppLog; got $lines")
        assertTrue(RESPONSE_BODY in loggedLines, "the response body reached AppLog; got $lines")
        client.close()
    }

    @Test
    fun `every client fails in seconds on a bad network`() = runTest {
        listOf(true, false).forEach { debug ->
            val seen = mutableListOf<HttpRequestData>()
            val client = buildHttpClient(engine(seen), debug)
            assertNotNull(client.pluginOrNull(HttpTimeout), "debug=$debug")

            KtorPollenApiService(client).getPollenData(indicators = "48", range = "01.10.2026,01.10.2026")

            val timeouts = assertNotNull(seen.single().getCapabilityOrNull(HttpTimeoutCapability), "debug=$debug")
            assertEquals(10_000L, timeouts.connectTimeoutMillis, "connect, debug=$debug")
            assertEquals(10_000L, timeouts.socketTimeoutMillis, "read, debug=$debug")
            assertEquals(20_000L, timeouts.requestTimeoutMillis, "call, debug=$debug")
            client.close()
        }
    }

    @Test
    fun `a release client has no logging plugin`() = runTest {
        recordHttpClientLog()
        val client = buildHttpClient(engine(), debug = false)

        assertNull(client.pluginOrNull(Logging))
        KtorPollenApiService(client).getPollenData(indicators = "48", range = "01.10.2026,01.10.2026")

        assertEquals(emptyList<String>(), recorded(), "a release client writes no HTTP line")
        client.close()
    }

    private companion object {
        const val RESPONSE_BODY = "[]"
    }
}
