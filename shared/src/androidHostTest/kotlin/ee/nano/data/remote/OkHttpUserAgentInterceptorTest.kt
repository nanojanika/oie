package ee.nano.data.remote

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OkHttpUserAgentInterceptorTest {

    private fun userAgentSentFor(incoming: Request): String? {
        val chain = mockk<Interceptor.Chain>()
        val sent = slot<Request>()
        every { chain.request() } returns incoming
        every { chain.proceed(capture(sent)) } answers {
            Response.Builder().request(sent.captured).protocol(Protocol.HTTP_1_1).code(200).message("OK").build()
        }
        okHttpUserAgentInterceptor.intercept(chain)
        return sent.captured.header("User-Agent")
    }

    @Test
    fun `ktor's default user agent is replaced by okhttp's own`() {
        val incoming = Request.Builder().url("https://www.ohuseire.ee/api/monitoring/et").header("User-Agent", "Ktor client").build()
        assertEquals(POLLEN_USER_AGENT, userAgentSentFor(incoming))
    }

    @Test
    fun `a request without a user agent gets okhttp's own too`() {
        val incoming = Request.Builder().url("https://air-quality-api.open-meteo.com/v1/air-quality").build()
        assertEquals(POLLEN_USER_AGENT, userAgentSentFor(incoming))
    }

    @Test
    fun `the value is okhttp's version string as pollen's BridgeInterceptor wrote it`() {
        assertTrue(POLLEN_USER_AGENT, POLLEN_USER_AGENT.matches(Regex("""okhttp/\d+\.\d+\.\d+""")))
        assertEquals("okhttp/${okhttp3.OkHttp.VERSION}", POLLEN_USER_AGENT)
    }
}
