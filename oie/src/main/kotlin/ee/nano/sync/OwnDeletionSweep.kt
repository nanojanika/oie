package ee.nano.sync

import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.OwnDocIdentity
import ee.nano.domain.model.OwnEntryIdentity
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.domain.model.OwnQuickMarkIdentity
import ee.nano.domain.model.OwnTakenIdentity
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.sync.OwnCollection
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class OwnDeletionSweep(
    scope: CoroutineScope,
    private val own: OwnRecordsListeners,
    private val wipe: ILocalDataWipe,
    private val reminders: IMedicationReminderScheduler,
    private val lock: Mutex
) {
    private val swept = LinkedHashMap<OwnDocIdentity, SweptOwnRecord>()

    init {
        scope.launch { own.removedDocuments.collect { if (it.isNotEmpty()) sweep() } }
        scope.launch { own.collections.collect { restore(it); if (own.removedDocuments.value.isNotEmpty()) sweep() } }
    }

    suspend fun sweep() = lock.withLock {
        val latest = own.collections.value
        val gone = own.takeRemoved { latest[it.collection]?.fromServer == true }.filter { identity ->
            latest[identity.collection]?.let { identity.docId !in it.ids } == true
        }
        if (gone.isEmpty()) return@withLock
        try {
            wipe.deleteSyncedOwnRecords(gone).forEach { record ->
                record.course?.let { reminders.cancelReminder(it) }
                if (record.mark != null || record.quickMark != null || record.entry != null) remember(record)
            }
            AppLog.i(TAG) { "Removed records deleted on another device: ${gone.size} checked" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Removing records deleted on another device failed", e)
        }
    }

    private suspend fun restore(collections: Map<String, OwnCollection>) {
        if (swept.isEmpty()) return
        lock.withLock {
            val back = collections.values.filter { it.fromServer }.flatMap { it.identities }.mapNotNull { swept[it] }
            back.forEach { record ->
                swept.remove(record.identity)
                try {
                    if (wipe.restoreSweptOwnRecord(record)) AppLog.i(TAG) { "Restored a record undone on another device" }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Restoring a record undone on another device failed", e)
                }
            }
        }
    }

    private fun remember(record: SweptOwnRecord) {
        swept[record.identity] = record
        if (swept.size > KEPT) swept.remove(swept.keys.first())
    }

    private companion object {
        const val TAG = "OwnDeletionSweep"
        const val KEPT = 200
    }
}

private val OwnDocIdentity.collection: String
    get() = when (this) {
        is OwnMarkIdentity -> "symptomMarks"
        is OwnQuickMarkIdentity -> "quickMarks"
        is OwnEntryIdentity -> "diaryEntries"
        is OwnCourseIdentity -> "medicationEntries"
        is OwnTakenIdentity -> "medicationTakenLogs"
    }
