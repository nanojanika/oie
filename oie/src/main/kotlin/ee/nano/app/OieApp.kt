package ee.nano.app

import ee.nano.BuildConfig
import ee.nano.util.IClock
import ee.nano.util.DateUtils
import ee.nano.di.appModules
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.notification.NotificationChannels
import ee.nano.sync.AccountDeletionGuard
import ee.nano.sync.IdentitySwitchTidyUp
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.SyncBacklogScheduler
import ee.nano.sync.SyncService
import ee.nano.sync.SyncWorkerFactory

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.work.Configuration
import ee.nano.util.AppLog
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import java.io.File
import kotlinx.coroutines.CoroutineScope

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
            val resolved = FirebaseTarget.resolve(
                debugBuild = BuildConfig.DEBUG,
                instrumentedRunHost = instrumentedRunHost,
                emulatorDataMarker = BuildConfig.DEBUG && FirebaseTarget.hasEmulatorDataMarker(noBackupFilesDir),
                unmarkedFirestoreCache = BuildConfig.DEBUG && hasUnmarkedFirestoreCache(),
                optIns = FirebaseTarget.OptIns(
                    emulators = BuildConfig.USE_FIREBASE_EMULATORS,
                    emulatorHost = BuildConfig.FIREBASE_EMULATOR_HOST,
                    production = BuildConfig.FIREBASE_DEBUG_PRODUCTION,
                ),
            )
            val target = markInstall(resolved)
            firebaseTarget = target
            applyFirebaseTarget(target)
            if (target is FirebaseTarget.Off) firebaseAvailable = false
        } else {
            AppLog.i(TAG) { "Firebase target: none (no usable google-services.json); the app runs offline" }
        }
        koinApplication.koin.get<SyncService>()
        koinApplication.koin.get<OutboxFlusher>().start()
        koinApplication.koin.get<PendingRemoteCleanupFlusher>().start()
        koinApplication.koin.get<IdentitySwitchTidyUp>().start(koinApplication.koin.get())
        koinApplication.koin.get<SyncBacklogScheduler>().start()
        val clock = koinApplication.koin.get<IClock>()
        val appScope = koinApplication.koin.get<CoroutineScope>()
        koinApplication.koin.get<AccountDeletionGuard>().flushWhenReleased(appScope) {
            koinApplication.koin.get<SyncMedicationStatusesUseCase>().startDaily(appScope, today = { DateUtils.today(clock) })
        }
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

    private fun hasUnmarkedFirestoreCache(): Boolean =
        databaseList().any(FirebaseTarget::isFirestoreCache) && !File(noBackupFilesDir, FirebaseTarget.PRODUCTION_DATA_MARKER).isFile

    private fun markInstall(target: FirebaseTarget): FirebaseTarget {
        val marked = when {
            target is FirebaseTarget.Emulators -> FirebaseTarget.markEmulatorData(noBackupFilesDir)
            target == FirebaseTarget.Production && BuildConfig.DEBUG -> FirebaseTarget.markProductionData(noBackupFilesDir)
            else -> true
        }
        return if (marked) target else FirebaseTarget.Off(FirebaseTarget.Reason.MARKER_UNWRITABLE)
    }

    private fun applyFirebaseTarget(target: FirebaseTarget) {
        when (target) {
            FirebaseTarget.Production -> if (BuildConfig.DEBUG) {
                AppLog.w(TAG, "Firebase target: the production project (firebase.debug.production=true); sign-in and sync reach it")
            }
            is FirebaseTarget.Off -> AppLog.w(TAG, offMessage(target.reason))
            is FirebaseTarget.Emulators -> {
                com.google.firebase.firestore.FirebaseFirestore.getInstance().useEmulator(target.host, FirebaseTarget.FIRESTORE_EMULATOR_PORT)
                com.google.firebase.auth.FirebaseAuth.getInstance().useEmulator(target.host, FirebaseTarget.AUTH_EMULATOR_PORT)
                AppLog.w(
                    TAG,
                    "Firebase target: the local emulators, Firestore at ${target.host}:${FirebaseTarget.FIRESTORE_EMULATOR_PORT} " +
                        "and Auth at ${target.host}:${FirebaseTarget.AUTH_EMULATOR_PORT} " +
                        "(firebase emulators:start --only auth,firestore --project demo-pollen)"
                )
                if (instrumentedRunHost == null && File(noBackupFilesDir, FirebaseTarget.PRODUCTION_DATA_MARKER).isFile) {
                    AppLog.w(TAG, "This install used the production project; its session and cache now go to the emulators (pm clear for a clean start)")
                }
                if (instrumentedRunHost == null && BuildConfig.FIREBASE_DEBUG_PRODUCTION) {
                    AppLog.w(TAG, "firebase.debug.production=true is ignored while firestore.emulator=true")
                }
                warnIfLocalNetworkBlocked(target.host)
            }
        }
    }

    private fun offMessage(reason: FirebaseTarget.Reason): String = when (reason) {
        FirebaseTarget.Reason.NOT_OPTED_IN ->
            "Firebase target: off, the debug default (no sign-in, no sync). Opt in through local.properties: " +
                "firestore.emulator=true for the local emulators, or firebase.debug.production=true for the production project"
        FirebaseTarget.Reason.EMULATOR_DATA ->
            "Firebase target: off. This install used the Firebase emulators, so firebase.debug.production=true is refused " +
                "until the app is reinstalled or its data cleared (adb shell pm clear $packageName)"
        FirebaseTarget.Reason.UNMARKED_FIRESTORE_CACHE ->
            "Firebase target: off. This install holds a Firestore cache from that may come from the emulators, " +
                "so firebase.debug.production=true is refused until the app is reinstalled or its data cleared " +
                "(adb shell pm clear $packageName)"
        FirebaseTarget.Reason.MARKER_UNWRITABLE ->
            "Firebase target: off. The install's Firebase marker in no_backup/ could not be written, and without it " +
                "a later production opt-in could carry emulator data to the project"
    }

    private fun warnIfLocalNetworkBlocked(host: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN || isLoopback(host)) return
        if (checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) return
        AppLog.w(
            TAG,
            "The emulators at $host are on the local network, which stays blocked until " +
                "`adb shell pm grant $packageName ${Manifest.permission.ACCESS_LOCAL_NETWORK}` " +
                "(or Settings > Apps > Pollen > Permissions > Nearby devices)"
        )
    }

    companion object {
        private const val TAG = "OieApp"

        @VisibleForTesting
        internal fun isLoopback(host: String): Boolean {
            val name = host.trim().lowercase()
            return name == "localhost" || name == "::1" || name == "[::1]" || name.startsWith("127.")
        }
    }
}
