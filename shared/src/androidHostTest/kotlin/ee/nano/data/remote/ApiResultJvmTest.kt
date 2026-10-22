package ee.nano.data.remote

import ee.nano.domain.model.RemoteErrorKind
import ee.nano.domain.model.RemoteFetchException
import ee.nano.util.DefaultClock
import kotlinx.coroutines.test.runTest
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ApiResultJvmTest {

    @Test
    fun `no host - a socket timeout and the call timeout are network errors that leave as offline`() = runTest {
        listOf(UnknownHostException("ohuseire.ee"), SocketTimeoutException("read"), InterruptedIOException("timeout"))
            .forEach { cause ->
                val result = apiCall<Int> { throw cause }

                assertEquals(ApiResult.NetworkError(cause), result)
                val thrown = runCatching { result.getOrThrow() }.exceptionOrNull()
                assertEquals(RemoteErrorKind.OFFLINE, assertIs<RemoteFetchException>(thrown, "expected RemoteFetchException, got $thrown").kind)
            }
    }

    @Test
    fun `a lost connection to open-meteo leaves the data source as offline`() = runTest {
        val service = object : PollenForecastApiService {
            override suspend fun getForecast(
                latitude: Double,
                longitude: Double,
                hourly: String,
                domains: String,
                timezone: String,
                timeformat: String,
                forecastDays: Int,
                pastDays: Int
            ): OpenMeteoResponse = throw UnknownHostException("air-quality-api.open-meteo.com")
        }

        val thrown = runCatching { OpenMeteoRemoteDataSource(service, DefaultClock()).getLatestForecast("tallinn") }.exceptionOrNull()

        assertEquals(RemoteErrorKind.OFFLINE, assertIs<RemoteFetchException>(thrown, "expected RemoteFetchException, got $thrown").kind)
    }
}
