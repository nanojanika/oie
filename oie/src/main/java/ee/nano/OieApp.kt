package ee.nano

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log

class OieApp : Application() {

    var firebaseAvailable = false
        private set

    override fun onCreate() {
        super.onCreate()
        firebaseAvailable = checkFirebase()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        MedicationReminderReceiver.CHANNEL_ID,
                        "Ravimi meeldetuletused",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Meeldetuletused planeeritud ravimite võtmiseks"
                    }
                )
            }
        }
    }

    private fun checkFirebase(): Boolean = try {
        com.google.firebase.FirebaseApp.getInstance()
        true
    } catch (e: Exception) {
        Log.w(TAG, "Firebase not available (placeholder google-services.json?): ${e.message}")
        false
    }

    companion object {
        private const val TAG = "OieApp"
    }
}
