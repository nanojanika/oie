package ee.nano.data.remote

import ee.nano.data.repository.ForecastTimeoutException
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.isSourceServerFailure
import ee.nano.domain.model.remoteErrorKind
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class ApiResultTest {

    @Test
    fun `a value is a success`() = runTest {
        assertEquals(ApiResult.Success(42), apiCall { 42 })
    }

    @Test
    fun `an http status is an http error that leaves as a server fault`() = runTest {
        val http = HttpStatusException(503)
        val result = apiCall<Int> { throw http }

        assertEquals(ApiResult.HttpError(503, http), result)
        assertEquals(RemoteErrorKind.SERVER, kindThrownBy(result))
        assertSame(http, runCatching { result.getOrThrow() }.exceptionOrNull()?.cause, "the log keeps the request")
    }

    @Test
    fun `a lost connection and every timeout are network errors that leave as offline`() = runTest {
        listOf(
            IOException("ohuseire.ee"),
            HttpRequestTimeoutException("https://www.ohuseire.ee/api/monitoring/et", 20_000L),
            ConnectTimeoutException("connect"),
            SocketTimeoutException("read"),
            SharedFetchTimeoutException(20.seconds),
            ForecastTimeoutException("tallinn", 20.seconds)
        ).forEach { cause ->
            val result = apiCall<Int> { throw cause }

            assertEquals(ApiResult.NetworkError(cause), result)
            assertEquals(RemoteErrorKind.OFFLINE, kindThrownBy(result))
        }
    }

    @Test
    fun `cancellation is rethrown - not mapped`() = runTest {
        val cancellation = CancellationException("left the screen")

        val thrown = assertFailsWith<CancellationException>("cancellation was swallowed") { apiCall<Int> { throw cancellation } }

        assertSame(cancellation, thrown)
    }

    @Test
    fun `any other failure propagates unchanged and reads as a server fault`() = runTest {
        val malformed = SerializationException("bad body")

        val thrown = assertFailsWith<SerializationException>("the failure was swallowed") { apiCall<Int> { throw malformed } }

        assertSame(malformed, thrown)
        assertEquals(RemoteErrorKind.SERVER, malformed.remoteErrorKind())
        assertEquals(RemoteErrorKind.SERVER, IllegalStateException("boom").remoteErrorKind())
    }

    @Test
    fun `a plain io failure - such as the forecast timeout - reads as offline`() {
        assertEquals(RemoteErrorKind.OFFLINE, IOException("timed out").remoteErrorKind())
        assertEquals(RemoteErrorKind.SERVER, RemoteFetchException(RemoteErrorKind.SERVER, "HTTP 500").remoteErrorKind())
    }

    @Test
    fun `only a 5xx status reads as the source being down`() = runTest {
        suspend fun thrownBy(failure: Exception): Throwable =
            runCatching { apiCall<Int> { throw failure }.getOrThrow() }.exceptionOrNull()!!

        listOf(500, 502, 503, 599).forEach { code ->
            val down = thrownBy(HttpStatusException(code))
            assertTrue(down.isSourceServerFailure(), "HTTP $code")
            assertTrue(RemoteFetchException(RemoteErrorKind.SERVER, "shared fetch failed", down).isSourceServerFailure(), "wrapped HTTP $code")
        }
        listOf(400, 404, 429).forEach { code ->
            assertFalse(thrownBy(HttpStatusException(code)).isSourceServerFailure(), "HTTP $code")
        }
        assertFalse(thrownBy(IOException("no route")).isSourceServerFailure())
        assertFalse(SerializationException("bad body").isSourceServerFailure())
    }

    private fun kindThrownBy(result: ApiResult<Int>): RemoteErrorKind {
        val thrown = runCatching { result.getOrThrow() }.exceptionOrNull()
        return assertIs<RemoteFetchException>(thrown, "expected RemoteFetchException, got $thrown").kind
    }
}
