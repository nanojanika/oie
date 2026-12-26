package ee.nano.notification

import ee.nano.data.local.DiaryDatabase
import ee.nano.domain.enum.DatabaseOpenFailure
import ee.nano.domain.enum.DatabaseOpenFailure.CANNOT_OPEN
import ee.nano.domain.enum.DatabaseOpenFailure.NEEDS_UPDATE

object DatabaseUpdateRules {

    internal fun needsUpdate(error: Exception): Boolean =
        error is IllegalStateException && !error.message.orEmpty().startsWith(ROOM_LOCK_FAILURE)

    internal const val ROOM_LOCK_FAILURE = "Unable to open database"
}

sealed interface DatabaseOpenResult {
    data class Opened(val db: DiaryDatabase) : DatabaseOpenResult
    data class Failed(val failure: DatabaseOpenFailure) : DatabaseOpenResult
}

internal fun failureOf(error: Exception): DatabaseOpenFailure =
    if (DatabaseUpdateRules.needsUpdate(error)) NEEDS_UPDATE else CANNOT_OPEN
