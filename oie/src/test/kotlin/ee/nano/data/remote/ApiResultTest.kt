package ee.nano.data.remote

import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import ee.nano.domain.model.remoteErrorKind
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

class ApiResultTest {

    @Test
    fun `a value is a success`() = runBlocking {
        assertEquals(ApiResult.Success(42), apiCall { 42 })
    }

    @Test
    fun `an http status is an http error that leaves as a server fault`() = runBlocking {
        val http = httpError(503)
        val result = apiCall<Int> { throw http }

        assertEquals(ApiResult.HttpError(503, http), result)
        assertEquals(RemoteErrorKind.SERVER, kindThrownBy(result))
        assertSame("the log keeps the request", http, runCatching { result.getOrThrow() }.exceptionOrNull()?.cause)
    }

    @Test
    fun `no host, a socket timeout and the call timeout are network errors that leave as offline`() = runBlocking {
        listOf(UnknownHostException("ohuseire.ee"), SocketTimeoutException("read"), InterruptedIOException("timeout"))
            .forEach { cause ->
                val result = apiCall<Int> { throw cause }

                assertEquals(ApiResult.NetworkError(cause), result)
                assertEquals(RemoteErrorKind.OFFLINE, kindThrownBy(result))
            }
    }

    @Test
    fun `cancellation is rethrown, not mapped`() = runBlocking {
        val cancellation = CancellationException("left the screen")
        try {
            apiCall<Int> { throw cancellation }
            fail("cancellation was swallowed")
        } catch (e: CancellationException) {
            assertSame(cancellation, e)
        }
    }

    @Test
    fun `any other failure propagates unchanged and reads as a server fault`() = runBlocking {
        val malformed = SerializationException("bad body")
        try {
            apiCall<Int> { throw malformed }
            fail("the failure was swallowed")
        } catch (e: SerializationException) {
            assertSame(malformed, e)
        }
        assertEquals(RemoteErrorKind.SERVER, malformed.remoteErrorKind())
        assertEquals(RemoteErrorKind.SERVER, IllegalStateException("boom").remoteErrorKind())
    }

    @Test
    fun `a plain io failure, such as the forecast timeout, reads as offline`() {
        assertEquals(RemoteErrorKind.OFFLINE, IOException("timed out").remoteErrorKind())
        assertEquals(RemoteErrorKind.SERVER, RemoteFetchException(RemoteErrorKind.SERVER, "HTTP 500").remoteErrorKind())
    }

    private fun kindThrownBy(result: ApiResult<Int>): RemoteErrorKind {
        val thrown = runCatching { result.getOrThrow() }.exceptionOrNull()
        assertTrue("expected RemoteFetchException, got $thrown", thrown is RemoteFetchException)
        return (thrown as RemoteFetchException).kind
    }

    private fun httpError(code: Int) = HttpException(Response.error<Any>(code, "".toResponseBody(null)))
}
