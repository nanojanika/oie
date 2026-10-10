package ee.nano.di

import ee.nano.BuildConfig
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.data.remote.OieApiService
import ee.nano.data.remote.OieForecastApiService
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.Duration

val databaseModule = module {
    single { DiaryDatabase.getInstance(androidContext()) }
    single { get<DiaryDatabase>().diaryDao() }
    single { get<DiaryDatabase>().symptomDao() }
    single { get<DiaryDatabase>().medicationDao() }
}

val dataModule = module {

    single<IClock> { DefaultClock() }

    single { buildHttpClient(debug = BuildConfig.DEBUG) }

    single {
        createRetrofitService<OieApiService>(
            baseUrl = "https://www.ohuseire.ee/",
            client = get()
        )
    }

    single(named("openMeteo")) {
        createRetrofitService<OieForecastApiService>(
            baseUrl = "https://air-quality-api.open-meteo.com/",
            client = get()
        )
    }

    single { OpenMeteoRemoteDataSource(apiService = get(named("openMeteo"))) }
}

internal val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(10)

internal val READ_TIMEOUT: Duration = Duration.ofSeconds(10)

internal val CALL_TIMEOUT: Duration = Duration.ofSeconds(20)

internal fun buildHttpClient(debug: Boolean): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT)
        .readTimeout(READ_TIMEOUT)
        .callTimeout(CALL_TIMEOUT)
        .apply {
            if (debug) addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BODY })
        }
        .build()

internal val apiJson = Json { ignoreUnknownKeys = true }

private inline fun <reified T> createRetrofitService(baseUrl: String, client: OkHttpClient): T {
    return Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(apiJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(T::class.java)
}
