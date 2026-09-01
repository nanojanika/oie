package ee.nano.app

import ee.nano.di.dataModule
import ee.nano.di.repositoryModule
import ee.nano.di.viewModelModule
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.sync.SyncService

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class OieApp : Application() {

    var firebaseAvailable = false
        private set

    lateinit var syncService: SyncService
        private set

    override fun onCreate() {
        super.onCreate()
        val koinApplication = startKoin {
            androidContext(this@OieApp)
            modules(dataModule, repositoryModule, viewModelModule)
        }
        firebaseAvailable = checkFirebase()
        syncService = koinApplication.koin.get()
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
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Meeldetuletused planeeritud ravimite võtmiseks"
                        enableLights(true)
                        enableVibration(true)
                        lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                    }
                )
            }
        }
    }

    private fun checkFirebase(): Boolean = try {
        com.google.firebase.FirebaseApp.getInstance()
        true
    } catch (e: Exception) {
        try {
            com.google.firebase.FirebaseApp.initializeApp(this) != null
        } catch (e2: Exception) {
            Log.w(TAG, "Firebase not available: ${e2.message}")
            false
        }
    }

    companion object {
        private const val TAG = "OieApp"
    }
}
