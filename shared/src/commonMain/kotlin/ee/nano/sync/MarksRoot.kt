package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.FirebaseFirestore

internal fun FirebaseFirestore.marksRoot(currentUid: String, uid: String, isDependent: Boolean): DocumentReference =
    if (isDependent) collection("marks").document(currentUid).collection("dependents").document(uid)
    else collection("marks").document(uid)
