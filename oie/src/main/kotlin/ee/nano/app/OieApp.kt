package ee.nano.app

import ee.nano.BuildConfig
import ee.nano.di.appModules
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.notification.NotificationChannels
import ee.nano.sync.IdentitySwitchTidyUp
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.SyncBacklogScheduler
import ee.nano.sync.SyncService
import ee.nano.sync.SyncWorkerFactory

import android.app.Application
import androidx.annotation.VisibleForTesting
import androidx.work.Configuration
import ee.nano.util.AppLog
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import java.io.File

class OieApp : Application(), Configuration.Provider {

    var firebaseAvailable = false
        private set

    private var instrumentedRunHost: String? = null

    var firebaseTarget: FirebaseTarget? = null
        private set

    @VisibleForTesting
    fun useInstrumentedRunEmulators(host: String) {
        if (BuildConfig.DEBUG) instrumentedRunHost = host
    }

    override fun onCreate() {
        super.onCreate()
        val koinApplication = startKoin {
            androidContext(this@OieApp)
            modules(appModules)
        }
        firebaseAvailable = checkFirebase()
        if (firebaseAvailable) {
            val target = FirebaseTarget.resolve(
                instrumentedRunHost = instrumentedRunHost,
                connectedRunMarker = BuildConfig.DEBUG && File(noBackupFilesDir, FirebaseTarget.CONNECTED_RUN_MARKER).exists(),
                debugFirestoreEmulator = BuildConfig.USE_FIRESTORE_EMULATOR,
                debugFirestoreHost = BuildConfig.FIRESTORE_EMULATOR_HOST,
            )
            firebaseTarget = target
            if (target == FirebaseTarget.Off) {
                firebaseAvailable = false
                AppLog.w(TAG, "This install ran connected tests; Firebase stays off until the app is reinstalled or its data cleared")
            } else {
                applyFirebaseTarget(target)
            }
        }
        koinApplication.koin.get<SyncService>()
        koinApplication.koin.get<OutboxFlusher>().start()
        koinApplication.koin.get<PendingRemoteCleanupFlusher>().start()
        koinApplication.koin.get<IdentitySwitchTidyUp>().start(koinApplication.koin.get())
        koinApplication.koin.get<SyncBacklogScheduler>().start()
        koinApplication.koin.get<SyncMedicationStatusesUseCase>().startDaily(koinApplication.koin.get())
        NotificationChannels.refresh(this, koinApplication.koin.get<IUserProfileRepository>().getLanguage())
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().apply {
            GlobalContext.getOrNull()?.getOrNull<SyncWorkerFactory>()?.let { setWorkerFactory(it) }
        }.build()

    private fun checkFirebase(): Boolean = try {
        com.google.firebase.FirebaseApp.getInstance()
        true
    } catch (e: Exception) {
        try {
            com.google.firebase.FirebaseApp.initializeApp(this) != null
        } catch (e2: Exception) {
            AppLog.w(TAG, "Firebase not available", e2)
            false
        }
    }

    private fun applyFirebaseTarget(target: FirebaseTarget) {
        if (target !is FirebaseTarget.Emulators) return
        com.google.firebase.firestore.FirebaseFirestore.getInstance().useEmulator(target.host, FirebaseTarget.FIRESTORE_EMULATOR_PORT)
        AppLog.w(TAG, "Firestore uses the emulator at ${target.host}:${FirebaseTarget.FIRESTORE_EMULATOR_PORT}")
        if (target.authOnEmulator) {
            com.google.firebase.auth.FirebaseAuth.getInstance().useEmulator(target.host, FirebaseTarget.AUTH_EMULATOR_PORT)
            AppLog.w(TAG, "Auth uses the emulator at ${target.host}:${FirebaseTarget.AUTH_EMULATOR_PORT}")
        }
    }

    companion object {
        private const val TAG = "OieApp"
    }
}
