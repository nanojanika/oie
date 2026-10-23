package ee.nano.app

import java.io.File
import java.io.IOException

sealed interface FirebaseTarget {

    data object Production : FirebaseTarget

    data class Emulators(val host: String) : FirebaseTarget

    data class Off(val reason: Reason) : FirebaseTarget

    data class OptIns(val emulators: Boolean, val emulatorHost: String, val production: Boolean)

    enum class Reason {
        NOT_OPTED_IN,

        EMULATOR_DATA,

        UNMARKED_FIRESTORE_CACHE,

        MARKER_UNWRITABLE,
    }

    companion object {
        const val FIRESTORE_EMULATOR_PORT = 8080
        const val AUTH_EMULATOR_PORT = 9099

        const val EMULATOR_DATA_MARKER = "firebase-emulator-data"

        const val LEGACY_CONNECTED_RUN_MARKER = "connected-test-run"

        const val PRODUCTION_DATA_MARKER = "firebase-production-data"

        fun isFirestoreCache(databaseName: String): Boolean = databaseName.startsWith("firestore.")

        fun hasEmulatorDataMarker(noBackupDir: File): Boolean =
            File(noBackupDir, EMULATOR_DATA_MARKER).isFile || File(noBackupDir, LEGACY_CONNECTED_RUN_MARKER).isFile

        fun markEmulatorData(noBackupDir: File): Boolean = mark(noBackupDir, EMULATOR_DATA_MARKER)

        fun markProductionData(noBackupDir: File): Boolean = mark(noBackupDir, PRODUCTION_DATA_MARKER)

        private fun mark(noBackupDir: File, name: String): Boolean = try {
            File(noBackupDir, name).let { it.createNewFile() || it.isFile }
        } catch (e: IOException) {
            false
        }

        fun resolve(
            debugBuild: Boolean,
            instrumentedRunHost: String?,
            emulatorDataMarker: Boolean,
            unmarkedFirestoreCache: Boolean,
            optIns: OptIns,
        ): FirebaseTarget = when {
            !debugBuild -> Production
            instrumentedRunHost != null -> {
                require(instrumentedRunHost.isNotBlank()) { "An instrumented run needs an emulator host" }
                Emulators(instrumentedRunHost)
            }
            optIns.emulators -> Emulators(optIns.emulatorHost)
            optIns.production && emulatorDataMarker -> Off(Reason.EMULATOR_DATA)
            optIns.production && unmarkedFirestoreCache -> Off(Reason.UNMARKED_FIRESTORE_CACHE)
            optIns.production -> Production
            else -> Off(Reason.NOT_OPTED_IN)
        }
    }
}

