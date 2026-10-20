package ee.nano.di

import ee.nano.testsupport.repoFile
import okhttp3.logging.HttpLoggingInterceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpClientLoggingTest {

    @Test
    fun `a debug client logs request and response bodies`() {
        val loggers = buildHttpClient(debug = true).interceptors.filterIsInstance<HttpLoggingInterceptor>()

        assertEquals(1, loggers.size)
        assertEquals(HttpLoggingInterceptor.Level.BODY, loggers.single().level)
    }

    @Test
    fun `the app's client is built with the build type's debug flag`() {
        val code = repoFile("pollen/src/main/kotlin/ee/nano/di/DataModule.kt").readText()

        assertTrue(Regex("""single\s*\{\s*buildHttpClient\(\s*debug\s*=\s*BuildConfig\.DEBUG\s*\)\s*}""").containsMatchIn(code))
        assertTrue("import ee.nano.BuildConfig" in code)
        assertEquals(2, Regex("""buildHttpClient\(""").findAll(code).count())
    }

    @Test
    fun `every client fails in seconds on a bad network`() {
        listOf(true, false).map { buildHttpClient(debug = it) }.forEach { client ->
            assertEquals(10_000, client.connectTimeoutMillis)
            assertEquals(10_000, client.readTimeoutMillis)
            assertEquals(20_000, client.callTimeoutMillis)
        }
    }

    @Test
    fun `a release client has no logging interceptor`() {
        val client = buildHttpClient(debug = false)

        assertTrue(client.interceptors.none { it is HttpLoggingInterceptor })
        assertTrue(client.networkInterceptors.none { it is HttpLoggingInterceptor })
    }
}
