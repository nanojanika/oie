package ee.nano.notification

import android.content.Context
import android.util.Log
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.sync.SyncViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ReminderSyncManager(
    private val context: Context,
    private val syncViewModel: SyncViewModel,
    private val scope: CoroutineScope
) {
    private val TAG = "ReminderSyncManager"

    private val scheduledEntryIds = mutableSetOf<Long>()

    fun start() {
        scope.launch {
            syncViewModel.remoteOwnMedicationEntries.collectLatest { entries ->
                val records = syncViewModel.remoteOwnMedicationRecords.value.associateBy { it.id }
                val myNickname = syncViewModel.activeProfile.value.nickname
                syncReminders(entries, records, myNickname)
            }
        }

        scope.launch {
            syncViewModel.childrenMedicationEntries.collectLatest { childMap ->
                val allChildRecords = syncViewModel.childrenMedicationRecords.value
                val linkedChildren = syncViewModel.linkedChildren.value.associateBy { it.uid }

                childMap.forEach { (childUid, entries) ->
                    val records = allChildRecords[childUid]?.associateBy { it.id } ?: emptyMap()
                    val childNickname = linkedChildren[childUid]?.nickname
                    syncReminders(entries, records, childNickname)
                }
            }
        }

        scope.launch {
            syncViewModel.dependentMedicationEntries.collectLatest { depMap ->
                val allDepRecords = syncViewModel.dependentMedicationRecords.value
                val dependents = syncViewModel.dependents.value.associateBy { it.id }

                depMap.forEach { (depId, entries) ->
                    val records = allDepRecords[depId]?.associateBy { it.id } ?: emptyMap()
                    val depNickname = dependents[depId]?.nickname
                    syncReminders(entries, records, depNickname)
                }
            }
        }
    }

    private fun syncReminders(
        entries: List<MedicationEntry>,
        records: Map<Long, MedicationRecord>,
        personName: String?
    ) {
        val activeEntries = entries.filter { it.reminderEnabled && it.status != ee.nano.domain.enum.MedicationStatus.COMPLETED }
        
        activeEntries.forEach { entry ->
            val medicationName = records[entry.medicationId]?.name ?: ""
            MedicationReminderScheduler.scheduleReminder(context, entry, medicationName, personName)
            scheduledEntryIds.add(entry.id)
            Log.d(TAG, "Synced remote reminder for ${personName ?: "self"}: $medicationName at ${entry.reminderTime}")
        }
    }
}
