package ee.nano.notification

import androidx.room3.useReaderConnection
import ee.nano.data.local.DiaryDatabase
import ee.nano.domain.enum.DatabaseOpenFailure
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal class IosDiaryDatabaseOpener(
    private val database: () -> DiaryDatabase,
    private val io: CoroutineDispatcher,
) : IDiaryDatabaseOpener {
    override suspend fun open(): DatabaseOpenFailure? = withContext(io) {
        try {
            database().useReaderConnection { it.usePrepared("PRAGMA user_version") { version -> version.step() } }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Diary database could not be opened", e)
            failureOf(e)
        }
    }

    private companion object {
        const val TAG = "DiaryDatabaseOpener"
    }
}
