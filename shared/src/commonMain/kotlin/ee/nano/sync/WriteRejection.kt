package ee.nano.sync

import dev.gitlive.firebase.firestore.FirebaseFirestoreException
import dev.gitlive.firebase.firestore.FirestoreExceptionCode
import dev.gitlive.firebase.firestore.code

internal fun Throwable.isPermissionDenied(): Boolean =
    this is FirebaseFirestoreException && code == FirestoreExceptionCode.PERMISSION_DENIED

internal fun Throwable.isNotFound(): Boolean =
    this is FirebaseFirestoreException && code == FirestoreExceptionCode.NOT_FOUND
