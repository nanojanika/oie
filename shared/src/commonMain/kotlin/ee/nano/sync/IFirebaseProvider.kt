package ee.nano.sync

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.FirebaseFirestore

interface IFirebaseProvider {
    val isAvailable: Boolean
    val auth: FirebaseAuth
    val firestore: FirebaseFirestore
}
