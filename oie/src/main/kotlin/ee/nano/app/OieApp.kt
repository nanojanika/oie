package ee.nano.app

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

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
