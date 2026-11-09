package ee.nano.sync

import ee.nano.app.BuildFlags
import kotlin.coroutines.cancellation.CancellationException

object FirebaseSpike {
    @Suppress("TooGenericExceptionCaught")
    suspend fun run(flags: BuildFlags): String {
        if (!flags.firebaseConfigured) return "Firebase off (no default Firebase app)"
        if (flags.debug && !flags.useFirebaseEmulators && !flags.firebaseDebugProduction) {
            return "Firebase off (debug build without opt-in, as pollen)"
        }
        return try {
            val provider = FirebaseProviderImpl(flags)
            val auth = provider.auth
            val firestore = provider.firestore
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
