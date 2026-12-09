package ee.nano.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.work.Configuration
import com.google.firebase.FirebaseApp
import ee.nano.BuildConfig
import ee.nano.di.metro.androidWorkManagerConfiguration
import ee.nano.di.metro.startAndroidRuntime
import ee.nano.util.AndroidLogSink
import ee.nano.util.AppLog
import java.io.File

class PollenApp : Application(), Configuration.Provider {
    lateinit var flags: BuildFlags
        private set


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
        flags = startFlags(requested, firebaseUp = checkFirebase()) { resolveFirebaseFlags(it) }
        firebaseTarget?.let(::logFirebaseTarget)
            ?: AppLog.i(TAG) { "Firebase target: none (no usable google-services.json); the app runs offline" }
        startAndroidRuntime(this, flags)
    }

    private fun checkFirebase(): Boolean = firebaseUp(
        existing = { FirebaseApp.getInstance() },
        initialize = { FirebaseApp.initializeApp(this) },
    )

    override val workManagerConfiguration: Configuration
        get() = androidWorkManagerConfiguration()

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

    private fun logFirebaseTarget(target: FirebaseTarget) {
        when (target) {
            FirebaseTarget.Production -> if (flags.debug) {
                AppLog.w(TAG, "Firebase target: the production project (firebase.debug.production=true); sign-in and sync reach it")
            }
            is FirebaseTarget.Off -> AppLog.w(TAG, offMessage(target.reason))
            is FirebaseTarget.Emulators -> {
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
            "Firebase target: off. This install holds a Firestore cache from an older build that may come from the emulators, " +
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
        private const val TAG = "PollenApp"

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        @VisibleForTesting
        internal fun firebaseUp(existing: () -> Any, initialize: () -> Any?): Boolean = try {
            val _ = existing()
            true
        } catch (e: Exception) {
            try {
                initialize() != null
            } catch (e2: Exception) {
                AppLog.w(TAG, "Firebase not available", e2)
                false
            }
        }

        @VisibleForTesting
        internal fun startFlags(requested: BuildFlags, firebaseUp: Boolean, resolve: (BuildFlags) -> BuildFlags): BuildFlags =
            if (firebaseUp) resolve(requested)
            else requested.copy(useFirebaseEmulators = false, firebaseDebugProduction = false, firebaseConfigured = false)

        @VisibleForTesting
        internal fun isLoopback(host: String): Boolean {
            val name = host.trim().lowercase()
            return name == "localhost" || name == "::1" || name == "[::1]" || name.startsWith("127.")
        }
    }
}

