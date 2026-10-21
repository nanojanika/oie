package ee.nano.sync

import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.auth.auth
import dev.gitlive.firebase.firestore.firestore
import ee.nano.app.BuildFlags
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.cancellation.CancellationException

object FirebaseSpike {
    private const val FIRESTORE_EMULATOR_PORT = 8080
    private const val AUTH_EMULATOR_PORT = 9099

    @OptIn(ExperimentalAtomicApi::class)
    private val emulatorsConfigured = AtomicBoolean(false)

    @OptIn(ExperimentalAtomicApi::class)
    @Suppress("TooGenericExceptionCaught")
    suspend fun run(flags: BuildFlags): String {
        if (flags.debug && !flags.useFirebaseEmulators && !flags.firebaseDebugProduction) {
            return "Firebase off (debug build without opt-in, as pollen)"
        }
        return try {
            val auth = Firebase.auth
            val firestore = Firebase.firestore
            if (flags.useFirebaseEmulators && emulatorsConfigured.compareAndSet(expectedValue = false, newValue = true)) {
                auth.useEmulator(flags.firebaseEmulatorHost, AUTH_EMULATOR_PORT)
                firestore.useEmulator(flags.firebaseEmulatorHost, FIRESTORE_EMULATOR_PORT)
            }
            val uid = (if (flags.useFirebaseEmulators) null else auth.currentUser?.uid)
                ?: auth.signInAnonymously().user?.uid
                ?: return "sign-in returned no user"
            val profile = firestore.collection("users").document(uid).collection("profile").document("data").get()
            val role = if (profile.exists) profile.get<String?>("role") else null
            val inactive = if (profile.exists) profile.get<Boolean?>("isInactive") else null
            val pendingDeletion = if (profile.exists) profile.get<Boolean?>("pendingDeletion") else null
            val target = if (flags.useFirebaseEmulators) "emulators @ ${flags.firebaseEmulatorHost}" else "production"
            "uid=$uid, exists=${profile.exists}, role=$role, inactive=$inactive, pendingDeletion=$pendingDeletion, " +
                "fromCache=${profile.metadata.isFromCache} ($target)"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "exception: ${e::class.simpleName}: ${e.message}"
        }
    }
}
