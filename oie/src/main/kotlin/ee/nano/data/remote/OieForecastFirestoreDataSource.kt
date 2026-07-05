package ee.nano.data.remote

import com.google.firebase.firestore.FirebaseFirestore
import ee.nano.domain.model.OieForecastSnapshot
import kotlinx.coroutines.tasks.await

class OieForecastFirestoreDataSource(
    private val firestore: FirebaseFirestore?
) {
    suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? {
        val db = firestore ?: return null
        val document = db
            .collection("oieForecasts")
            .document(locationId)
            .get()
            .await()

        return if (document.exists()) document.toOieForecastSnapshot() else null
    }
}
