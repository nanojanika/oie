package ee.nano.sync

import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.auth.auth
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.firestore
import ee.nano.app.BuildFlags
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

class FirebaseProviderImpl(private val flags: BuildFlags) : IFirebaseProvider {
    override val isAvailable: Boolean
        get() = flags.firebaseConfigured && (!flags.debug || flags.useFirebaseEmulators || flags.firebaseDebugProduction)

    override val auth: FirebaseAuth
        get() = Firebase.auth.also { configureEmulators(it, Firebase.firestore) }

    override val firestore: FirebaseFirestore
        get() = Firebase.firestore.also { configureEmulators(Firebase.auth, it) }

    @OptIn(ExperimentalAtomicApi::class)
    private fun configureEmulators(auth: FirebaseAuth, firestore: FirebaseFirestore) {
        if (flags.useFirebaseEmulators && emulatorsConfigured.compareAndSet(false, true)) {
            auth.useEmulator(flags.firebaseEmulatorHost, AUTH_EMULATOR_PORT)
            firestore.useEmulator(flags.firebaseEmulatorHost, FIRESTORE_EMULATOR_PORT)
        }
    }

    private companion object {
        const val FIRESTORE_EMULATOR_PORT = 8080
        const val AUTH_EMULATOR_PORT = 9099

        @OptIn(ExperimentalAtomicApi::class)
        val emulatorsConfigured = AtomicBoolean(false)
    }
}
