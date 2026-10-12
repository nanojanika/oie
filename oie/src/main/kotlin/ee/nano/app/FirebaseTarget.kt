package ee.nano.app

sealed interface FirebaseTarget {

    data object Production : FirebaseTarget

    data class Emulators(val host: String, val authOnEmulator: Boolean) : FirebaseTarget

    data object Off : FirebaseTarget

    companion object {
        const val FIRESTORE_EMULATOR_PORT = 8080
        const val AUTH_EMULATOR_PORT = 9099

        const val CONNECTED_RUN_MARKER = "connected-test-run"

        fun resolve(
            instrumentedRunHost: String?,
            connectedRunMarker: Boolean,
            debugFirestoreEmulator: Boolean,
            debugFirestoreHost: String,
        ): FirebaseTarget = when {
            instrumentedRunHost != null -> {
                require(instrumentedRunHost.isNotBlank()) { "An instrumented run needs an emulator host" }
                Emulators(instrumentedRunHost, authOnEmulator = true)
            }
            connectedRunMarker -> Off
            debugFirestoreEmulator -> Emulators(debugFirestoreHost, authOnEmulator = false)
            else -> Production
        }
    }
}
