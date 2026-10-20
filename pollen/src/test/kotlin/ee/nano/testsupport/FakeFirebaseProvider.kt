package ee.nano.testsupport

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import ee.nano.sync.IFirebaseProvider

class FakeFirebaseProvider(
    override val isAvailable: Boolean = false,
    private val authInstance: FirebaseAuth? = null,
    private val firestoreInstance: FirebaseFirestore? = null,
) : IFirebaseProvider {

    override val auth: FirebaseAuth
        get() = authInstance ?: throw IllegalStateException(NO_DEFAULT_APP)

    override val firestore: FirebaseFirestore
        get() = firestoreInstance ?: throw IllegalStateException(NO_DEFAULT_APP)

    companion object {
        private const val NO_DEFAULT_APP = "Default FirebaseApp is not initialized in this process"

        fun online(auth: FirebaseAuth, firestore: FirebaseFirestore) =
            FakeFirebaseProvider(isAvailable = true, authInstance = auth, firestoreInstance = firestore)
    }
}
