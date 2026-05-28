package ee.ohuseire.oie

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit

class OieRepository {
    private val json = Json { ignoreUnknownKeys = true }
    
    private val logging = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BODY
    }
    
    private val client = OkHttpClient.Builder()
        .addInterceptor(logging)
        .build()

    private val api = Retrofit.Builder()
        .baseUrl("https://www.ohuseire.ee/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(OieApiService::class.java)

    suspend fun getOieData(range: String): List<OieMeasurement> {
        return api.getOieData(
            indicators = "44,47,48,49,51,57,59,62",
            range = range
        )
    }
}
