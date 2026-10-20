package ee.nano.sync

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

interface IFirebaseProvider {
    val isAvailable: Boolean
    val auth: FirebaseAuth
    val firestore: FirebaseFirestore
}
