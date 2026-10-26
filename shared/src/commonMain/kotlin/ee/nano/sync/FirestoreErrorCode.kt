package ee.nano.sync

import dev.gitlive.firebase.firestore.FirebaseFirestoreException
import dev.gitlive.firebase.firestore.code
import ee.nano.util.AppLog

fun installFirestoreErrorCodes() {
    AppLog.errorCodeOf = { error -> (error as? FirebaseFirestoreException)?.code?.name }
}
