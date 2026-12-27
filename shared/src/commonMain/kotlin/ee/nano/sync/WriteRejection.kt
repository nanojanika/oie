package ee.nano.sync

import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.FirebaseFirestoreException
import dev.gitlive.firebase.firestore.FirestoreExceptionCode
import dev.gitlive.firebase.firestore.Source
import ee.nano.data.remote.updatedAtOf
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException

internal fun Throwable.isPermissionDenied(): Boolean =
    this is FirebaseFirestoreException && code == FirestoreExceptionCode.PERMISSION_DENIED

internal fun Throwable.isNotFound(): Boolean =
    this is FirebaseFirestoreException && code == FirestoreExceptionCode.NOT_FOUND

internal suspend fun DocumentReference.holdsNewerThan(stamp: Long): Boolean = try {
    get(Source.SERVER).await().let { it.exists && it.updatedAtOf() > stamp }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AppLog.w("WriteRejection", "The server's copy of a refused write could not be read", e)
    false
}
