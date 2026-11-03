package ee.nano.app

import androidx.compose.runtime.staticCompositionLocalOf

data class BuildFlags(
    val debug: Boolean,
    val useFirebaseEmulators: Boolean,
    val firebaseEmulatorHost: String,
    val firebaseDebugProduction: Boolean,
    val firebaseConfigured: Boolean = true,
) {
    companion object {
        val PRODUCTION = BuildFlags(
            debug = false,
            useFirebaseEmulators = false,
            firebaseEmulatorHost = "",
            firebaseDebugProduction = false,
        )
    }
}

val LocalBuildFlags = staticCompositionLocalOf { BuildFlags.PRODUCTION }
