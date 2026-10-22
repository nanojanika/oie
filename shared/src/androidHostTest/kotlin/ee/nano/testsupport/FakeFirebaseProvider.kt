package ee.nano.testsupport

import com.google.firebase.auth.FirebaseAuth as NativeFirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore as NativeFirebaseFirestore
import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.sync.IFirebaseProvider

class FakeFirebaseProvider(
    override val isAvailable: Boolean = false,
    private val authInstance: FirebaseAuth? = null,
    private val firestoreInstance: FirebaseFirestore? = null,
) : IFirebaseProvider {
    override val auth: FirebaseAuth
        get() = authInstance ?: error(NO_DEFAULT_APP)

    override val firestore: FirebaseFirestore
        get() = firestoreInstance ?: error(NO_DEFAULT_APP)

    companion object {
        private const val NO_DEFAULT_APP = "Default FirebaseApp is not initialized in this process"

        fun online(auth: NativeFirebaseAuth, firestore: NativeFirebaseFirestore) = FakeFirebaseProvider(
            isAvailable = true,
            authInstance = FirebaseAuth::class.java.getConstructor(NativeFirebaseAuth::class.java).newInstance(auth),
            firestoreInstance = commonFirestore(firestore),
        )

        fun online(auth: NativeFirebaseAuth, firestore: FirebaseFirestore) = FakeFirebaseProvider(
            isAvailable = true,
            authInstance = FirebaseAuth::class.java.getConstructor(NativeFirebaseAuth::class.java).newInstance(auth),
            firestoreInstance = firestore,
        )
    }
}
