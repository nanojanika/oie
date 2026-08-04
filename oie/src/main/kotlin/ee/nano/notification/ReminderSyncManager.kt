package ee.nano.notification

import android.content.Context
import android.util.Log
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.sync.SyncViewModel
import kotlinx.coroutines.CoroutineScope
import ee.nano.util.DateUtils
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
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

        scope.launch {
            combine(
                syncViewModel.remoteOwnMedicationTakenLogs,
                syncViewModel.childrenMedicationTakenLogs,
                syncViewModel.dependentMedicationTakenLogs
            ) { remoteOwn, childrenMap, dependentMap ->
                val allLogs = remoteOwn + 
                             childrenMap.values.flatten() + 
                             dependentMap.values.flatten()
                allLogs.filter { it.date == DateUtils.today() }
            }.collectLatest { todayLogs ->
                if (todayLogs.isEmpty()) return@collectLatest
                
                val allEntries = syncViewModel.remoteOwnMedicationEntries.value +
                                syncViewModel.childrenMedicationEntries.value.values.flatten() +
                                syncViewModel.dependentMedicationEntries.value.values.flatten()
                
                val allRecords = syncViewModel.remoteOwnMedicationRecords.value +
                                syncViewModel.childrenMedicationRecords.value.values.flatten() +
                                syncViewModel.dependentMedicationRecords.value.values.flatten()
                
                val entryMap = allEntries.associateBy { it.id }
                val recordMap = allRecords.associateBy { it.id }
                
                val linkedChildren = syncViewModel.linkedChildren.value.associateBy { it.uid }
                val dependents = syncViewModel.dependents.value.associateBy { it.id }

                todayLogs.forEach { log ->
                    val remoteEntry = entryMap[log.medicationEntryId]
                    val entry = remoteEntry 
                               ?: syncViewModel.getLocalMedicationEntry(log.medicationEntryId)
                               ?: syncViewModel.getLocalMedicationEntryByRemoteId(log.medicationEntryId)
                    
                    if (entry == null || !entry.reminderEnabled) return@forEach
                    
                    val medName = recordMap[entry.medicationId]?.name 
                                 ?: syncViewModel.getLocalMedicationRecord(entry.medicationId)?.name
                                 ?: ""
                    
                    val personName = when {
                        entry.targetUid == null -> syncViewModel.activeProfile.value.nickname
                        linkedChildren.containsKey(entry.targetUid) -> linkedChildren[entry.targetUid]?.nickname
                        dependents.containsKey(entry.targetUid) -> dependents[entry.targetUid]?.nickname
                        else -> null
                    }
                    
                    MedicationReminderScheduler.cancelAndScheduleNext(context, entry, medName, personName)
                    Log.d(TAG, "Dismissed synced reminder for ${personName ?: "self"}: $medName (marked as taken today)")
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
