package ee.nano.di

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.google.firebase.firestore.FirebaseFirestore
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.remote.OieForecastFirestoreDataSource
import ee.nano.data.remote.OieApiService
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import retrofit2.Retrofit

val dataModule = module {

    single { DiaryDatabase.getInstance(androidContext()) }
    single { get<DiaryDatabase>().diaryDao() }

    single {
        HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }
    }

    single {
        OkHttpClient.Builder()
            .addInterceptor(get<HttpLoggingInterceptor>())
            .build()
    }

    single {
        val json = Json { ignoreUnknownKeys = true }
        Retrofit.Builder()
            .baseUrl("https://www.ohuseire.ee/")
            .client(get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(OieApiService::class.java)
    }

    single<FirebaseFirestore?> {
        try {
            com.google.firebase.FirebaseApp.getInstance()
            FirebaseFirestore.getInstance()
        } catch (e: Exception) {
            null
        }
    }
    single { OieForecastFirestoreDataSource(getOrNull<FirebaseFirestore>()) }
}
