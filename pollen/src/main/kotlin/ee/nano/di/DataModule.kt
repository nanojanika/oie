package ee.nano.di

import androidx.annotation.VisibleForTesting
import ee.nano.BuildConfig
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.remote.AppJson
import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.data.remote.PollenApiService
import ee.nano.data.remote.PollenForecastApiService
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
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
        createRetrofitService<PollenApiService>(
            baseUrl = OHUSEIRE_BASE_URL,
            client = get()
        )
    }

    single(named("openMeteo")) {
        createRetrofitService<PollenForecastApiService>(
            baseUrl = OPEN_METEO_BASE_URL,
            client = get()
        )
    }

    single { OpenMeteoRemoteDataSource(apiService = get(named("openMeteo")), clock = get()) }
}

internal const val OHUSEIRE_BASE_URL = "https://www.ohuseire.ee/"

internal const val OPEN_METEO_BASE_URL = "https://air-quality-api.open-meteo.com/"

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

@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal inline fun <reified T> createRetrofitService(baseUrl: String, client: OkHttpClient): T {
    return Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(T::class.java)
}

val databaseOpenModule = module {
    single<ee.nano.domain.repository.IDiaryDatabaseOpener> {
        ee.nano.notification.DiaryDatabaseOpenerImpl(context = androidContext(), io = get(IO_DISPATCHER))
    }
}
