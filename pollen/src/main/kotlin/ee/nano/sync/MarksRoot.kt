package ee.nano.sync

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore

internal fun FirebaseFirestore.marksRoot(currentUid: String, uid: String, isDependent: Boolean): DocumentReference =
    if (isDependent) collection("marks").document(currentUid).collection("dependents").document(uid)
    else collection("marks").document(uid)
