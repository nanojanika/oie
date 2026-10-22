package ee.nano.data.remote

import ee.nano.util.AppLog
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.plugin
import io.ktor.client.request.get
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal const val OHUSEIRE_BASE_URL = "https://www.ohuseire.ee/"

internal const val OPEN_METEO_BASE_URL = "https://air-quality-api.open-meteo.com/"

internal val CONNECT_TIMEOUT: Duration = 10.seconds

internal val READ_TIMEOUT: Duration = 10.seconds

internal val CALL_TIMEOUT: Duration = 20.seconds

internal const val HTTP_CLIENT_LOG_TAG = "HttpClient"

fun buildHttpClient(engine: HttpClientEngine, debug: Boolean): HttpClient =
    HttpClient(engine) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = CONNECT_TIMEOUT.inWholeMilliseconds
            socketTimeoutMillis = READ_TIMEOUT.inWholeMilliseconds
            requestTimeoutMillis = CALL_TIMEOUT.inWholeMilliseconds
        }
        if (debug) {
            install(Logging) {
                level = LogLevel.ALL
                logger = object : Logger {
                    override fun log(message: String) = AppLog.d(HTTP_CLIENT_LOG_TAG) { message }
                }
            }
        }
    }.apply {
        plugin(HttpSend).intercept { request ->
            request.headers.remove(HttpHeaders.Accept)
            request.headers.remove(ACCEPT_CHARSET_HEADER)
            execute(request)
        }
    }

internal const val ACCEPT_CHARSET_HEADER = "Accept-Charset"

internal suspend inline fun <reified T> HttpClient.getJson(urlString: String, vararg query: Pair<String, String>): T {
    val response = get(urlString) {
        url {
            for ((name, value) in query) encodedParameters.append(okHttpQueryEncode(name), okHttpQueryEncode(value))
        }
    }
    if (!response.status.isSuccess()) throw HttpStatusException(response.status.value)
    return AppJson.decodeFromString(response.bodyAsText())
}
