package ee.nano.sync

import com.google.firebase.firestore.FirebaseFirestoreException

internal fun Throwable.isPermissionDenied(): Boolean =
    this is FirebaseFirestoreException && code == FirebaseFirestoreException.Code.PERMISSION_DENIED
