package ee.nano.notification

import android.content.Context
import ee.nano.domain.enum.DatabaseOpenFailure
import ee.nano.domain.enum.DatabaseOpenFailure.CANNOT_OPEN
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.util.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

class DiaryDatabaseOpenerImpl(
    private val context: Context,
    private val io: CoroutineDispatcher,
    private val open: (Context) -> DatabaseOpenResult = { DatabaseUpdateNotice.openForResult(it) }
) : IDiaryDatabaseOpener {
    override suspend fun open(): DatabaseOpenFailure? = withContext(io) {
        try {
            when (val result = open(context)) {
                is DatabaseOpenResult.Opened -> null
                is DatabaseOpenResult.Failed -> result.failure
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.e(TAG, "Diary database open failed with an error", e)
            val _ = runCatching { DatabaseUpdateNotice.show(context, CANNOT_OPEN) }
            CANNOT_OPEN
        }
    }

    private companion object {
        const val TAG = "DiaryDatabaseOpener"
    }
}

