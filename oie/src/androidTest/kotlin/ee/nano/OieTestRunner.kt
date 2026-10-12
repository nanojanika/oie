package ee.nano

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.test.runner.AndroidJUnitRunner
import ee.nano.app.FirebaseTarget
import ee.nano.app.OieApp
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class OieTestRunner : AndroidJUnitRunner() {

    private lateinit var emulatorHost: String
    private lateinit var app: OieApp

    override fun onCreate(arguments: Bundle?) {
        emulatorHost = arguments?.getString(HOST_ARGUMENT)?.trim()?.takeIf { it.isNotEmpty() }
            ?: BuildConfig.FIRESTORE_EMULATOR_HOST.trim().ifEmpty { DEFAULT_HOST }
        grantLocalNetwork()
        super.onCreate(arguments)
    }

    private fun grantLocalNetwork() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN || !BuildConfig.DEBUG) return
        uiAutomation.grantRuntimePermission(targetContext.packageName, Manifest.permission.ACCESS_LOCAL_NETWORK)
        check(targetContext.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) {
            "${Manifest.permission.ACCESS_LOCAL_NETWORK} was not granted; the app cannot reach the Firebase emulators at $emulatorHost"
        }
    }

    override fun callApplicationOnCreate(app: Application) {
        val oieApp = checkNotNull(app as? OieApp) { "Expected OieApp, got ${app.javaClass.name}" }
        check(BuildConfig.DEBUG) { "Connected tests need the debug app; this one is a release build" }
        this.app = oieApp
        File(oieApp.noBackupFilesDir, FirebaseTarget.CONNECTED_RUN_MARKER).createNewFile()
        oieApp.useInstrumentedRunEmulators(emulatorHost)
        super.callApplicationOnCreate(app)
        val expected = FirebaseTarget.Emulators(emulatorHost, authOnEmulator = true)
        check(!oieApp.firebaseAvailable || oieApp.firebaseTarget == expected) {
            "OieApp applied ${oieApp.firebaseTarget} instead of $expected; the run could reach the production project"
        }
    }

    override fun onStart() {
        waitForIdleSync()
        if (app.firebaseAvailable) {
            val missing = missingEmulators(emulatorHost)
            check(missing.isEmpty()) {
                "Connected tests need the Firebase emulators; no ${missing.joinToString(" or ")} emulator answers " +
                    "at $emulatorHost. Start them from the repository root: " +
                    "firebase emulators:start --only auth,firestore --project demo-pollen" +
                    " (the host must be 10.0.2.2, localhost or 127.0.0.1, the debug network config's plain-HTTP hosts)"
            }
        }
        super.onStart()
    }

    private fun missingEmulators(host: String): List<String> {
        val deadline = SystemClock.elapsedRealtime() + PROBE_DEADLINE_MS
        var missing = EMULATORS.keys.toList()
        while (true) {
            missing = missing.filterNot { name -> answers(host, name) }
            if (missing.isEmpty() || SystemClock.elapsedRealtime() >= deadline) return missing
            SystemClock.sleep(PROBE_PAUSE_MS)
        }
    }

    private fun answers(host: String, name: String): Boolean {
        val (port, reply) = EMULATORS.getValue(name)
        return try {
            val connection = URL("http", host, port, "/").openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = CONNECT_TIMEOUT_MS
            try {
                connection.inputStream.bufferedReader().use { it.readText() }.contains(reply)
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            Log.w(TAG, "No $name emulator at $host:$port yet: $e")
            false
        }
    }

    companion object {
        const val HOST_ARGUMENT = "firebaseEmulatorHost"
        private const val DEFAULT_HOST = "10.0.2.2"
        private const val TAG = "OieTestRunner"
        private const val CONNECT_TIMEOUT_MS = 1_000
        private const val PROBE_PAUSE_MS = 500L
        private const val PROBE_DEADLINE_MS = 15_000L

        private val EMULATORS = mapOf(
            "Firestore" to (FirebaseTarget.FIRESTORE_EMULATOR_PORT to "Ok"),
            "Auth" to (FirebaseTarget.AUTH_EMULATOR_PORT to "authEmulator"),
        )
    }
}
