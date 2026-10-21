package ee.nano.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import ee.nano.App
import ee.nano.BuildConfig
import ee.nano.util.AndroidLogSink
import ee.nano.util.AppLog

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AppLog.install(debug = BuildConfig.DEBUG, sink = AndroidLogSink)
        val flags = BuildFlags(
            debug = BuildConfig.DEBUG,
            useFirebaseEmulators = BuildConfig.USE_FIREBASE_EMULATORS,
            firebaseEmulatorHost = BuildConfig.FIREBASE_EMULATOR_HOST,
            firebaseDebugProduction = BuildConfig.FIREBASE_DEBUG_PRODUCTION,
        )
        initFirebaseForSpike(flags)
        setContent { App(flags) }
    }

    private fun initFirebaseForSpike(flags: BuildFlags) {
        if (!flags.useFirebaseEmulators || FirebaseApp.getApps(this).isNotEmpty()) return
        val options = FirebaseOptions.Builder()
            .setProjectId("demo-pollen")
            .setApplicationId("1:000000000000:android:0000000000000000")
            .setApiKey("emulator")
            .build()
        FirebaseApp.initializeApp(this, options)
    }
}
