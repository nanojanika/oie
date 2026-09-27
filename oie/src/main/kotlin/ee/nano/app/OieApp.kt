package ee.nano.app

import ee.nano.data.local.UserProfileStore
import ee.nano.di.dataModule
import ee.nano.di.repositoryModule
import ee.nano.di.viewModelModule
import ee.nano.notification.NotificationChannels
import ee.nano.sync.SyncService

import android.app.Application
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
        NotificationChannels.refresh(this, koinApplication.koin.get<UserProfileStore>().getLanguage())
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
