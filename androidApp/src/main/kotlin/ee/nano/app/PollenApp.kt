package ee.nano.app

import android.app.Application
import androidx.annotation.VisibleForTesting
import androidx.work.Configuration
import com.google.firebase.FirebaseApp
import ee.nano.BuildConfig
import ee.nano.di.androidWorkManagerConfiguration
import ee.nano.di.startAndroidRuntime
import ee.nano.util.AndroidLogSink
import ee.nano.util.AppLog
import org.koin.core.KoinApplication
import java.io.File

class PollenApp : Application(), Configuration.Provider {
    lateinit var flags: BuildFlags
        private set

    private var koinApplication: KoinApplication? = null

    var firebaseTarget: FirebaseTarget? = null
        private set

    private var instrumentedRunHost: String? = null

    @VisibleForTesting
    fun useInstrumentedRunEmulators(host: String) {
        if (BuildConfig.DEBUG) instrumentedRunHost = host
    }

    override fun onCreate() {
        super.onCreate()
        AppLog.install(debug = BuildConfig.DEBUG, sink = AndroidLogSink)
        val requested = BuildFlags(
            debug = BuildConfig.DEBUG,
            useFirebaseEmulators = BuildConfig.USE_FIREBASE_EMULATORS,
            firebaseEmulatorHost = BuildConfig.FIREBASE_EMULATOR_HOST,
            firebaseDebugProduction = BuildConfig.FIREBASE_DEBUG_PRODUCTION,
        )
        flags = resolveFirebaseFlags(requested)
        if (!flags.debug || flags.useFirebaseEmulators || flags.firebaseDebugProduction) {
            checkNotNull(FirebaseApp.initializeApp(this) ?: FirebaseApp.getApps(this).firstOrNull()) {
                "Firebase is enabled but androidApp/google-services.json did not initialize a default app"
            }
        }
        koinApplication = startAndroidRuntime(this, flags)
    }

    override val workManagerConfiguration: Configuration
        get() = androidWorkManagerConfiguration(koinApplication?.koin)

    private fun resolveFirebaseFlags(requested: BuildFlags): BuildFlags {
        val target = FirebaseTarget.resolve(
            debugBuild = requested.debug,
            instrumentedRunHost = instrumentedRunHost,
            emulatorDataMarker = requested.debug && FirebaseTarget.hasEmulatorDataMarker(noBackupFilesDir),
            unmarkedFirestoreCache = requested.debug && hasUnmarkedFirestoreCache(),
            optIns = FirebaseTarget.OptIns(
                emulators = requested.useFirebaseEmulators,
                emulatorHost = requested.firebaseEmulatorHost,
                production = requested.firebaseDebugProduction,
            ),
        )
        return when (target) {
            FirebaseTarget.Production -> {
                if (requested.debug && !FirebaseTarget.markProductionData(noBackupFilesDir)) markerUnwritable(requested)
                else requested.copy(useFirebaseEmulators = false, firebaseDebugProduction = requested.debug).also { firebaseTarget = target }
            }
            is FirebaseTarget.Emulators -> {
                if (!FirebaseTarget.markEmulatorData(noBackupFilesDir)) markerUnwritable(requested)
                else requested.copy(useFirebaseEmulators = true, firebaseEmulatorHost = target.host, firebaseDebugProduction = false)
                    .also { firebaseTarget = target }
            }
            is FirebaseTarget.Off -> requested.offline().also { firebaseTarget = target }
        }
    }

    private fun markerUnwritable(requested: BuildFlags): BuildFlags {
        firebaseTarget = FirebaseTarget.Off(FirebaseTarget.Reason.MARKER_UNWRITABLE)
        return requested.offline()
    }

    private fun BuildFlags.offline() = copy(useFirebaseEmulators = false, firebaseDebugProduction = false)

    private fun hasUnmarkedFirestoreCache(): Boolean =
        databaseList().any(FirebaseTarget::isFirestoreCache) &&
            !File(noBackupFilesDir, FirebaseTarget.PRODUCTION_DATA_MARKER).isFile
}

