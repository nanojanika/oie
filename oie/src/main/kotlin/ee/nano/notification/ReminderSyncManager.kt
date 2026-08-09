package ee.nano.notification

import android.content.Context
import android.util.Log
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.sync.SyncViewModel
import kotlinx.coroutines.CoroutineScope
import ee.nano.util.DateUtils
import kotlinx.coroutines.delay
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
    
    private val takenTodayIds = mutableSetOf<Long>()
    private var lastDate = DateUtils.today()

    fun start() {
        scope.launch {
            while (true) {
                delay(60_000L)
                val today = DateUtils.today()
                if (today != lastDate) {
                    Log.i(TAG, "New day detected: $today (was $lastDate). Resetting reminders.")
                    lastDate = today
                    MedicationReminderScheduler.rescheduleAllReminders(context)
                }
            }
        }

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
                
                val allEntries = syncViewModel.remoteOwnMedicationEntries.value +
                                syncViewModel.childrenMedicationEntries.value.values.flatten() +
                                syncViewModel.dependentMedicationEntries.value.values.flatten()
                
                val remoteToLocalMap = allEntries.filter { it.remoteId != null }.associate { it.remoteId!! to it.id }

                val today = DateUtils.today()
                allLogs.filter { it.date == today }.map { log ->
                    remoteToLocalMap[log.medicationEntryId] ?: log.medicationEntryId
                }.toSet()
            }.collectLatest { currentTakenIds ->
                val newlyUnmarked = takenTodayIds - currentTakenIds
                if (newlyUnmarked.isNotEmpty()) {
                    Log.d(TAG, "Medications unmarked via sync: $newlyUnmarked. Re-scheduling.")
                    val allEntries = syncViewModel.remoteOwnMedicationEntries.value +
                                    syncViewModel.childrenMedicationEntries.value.values.flatten() +
                                    syncViewModel.dependentMedicationEntries.value.values.flatten()
                    val entryMap = allEntries.associateBy { it.id }
                    val records = syncViewModel.remoteOwnMedicationRecords.value +
                                 syncViewModel.childrenMedicationRecords.value.values.flatten() +
                                 syncViewModel.dependentMedicationRecords.value.values.flatten()
                    val recordMap = records.associateBy { it.id }

                    newlyUnmarked.forEach { entryId ->
                        val entry = entryMap[entryId] ?: syncViewModel.getLocalMedicationEntry(entryId)
                        if (entry != null && entry.reminderEnabled) {
                            val medName = recordMap[entry.medicationId]?.name ?: ""
                            val personName = syncViewModel.getPersonName(entry.targetUid)
                            MedicationReminderScheduler.scheduleReminder(context, entry, medName, personName)
                        }
                    }
                }

                val newlyMarked = currentTakenIds - takenTodayIds
                if (newlyMarked.isNotEmpty()) {
                    Log.d(TAG, "Medications marked via sync: $newlyMarked. Cancelling today's reminders.")
                    val allEntries = syncViewModel.remoteOwnMedicationEntries.value +
                                    syncViewModel.childrenMedicationEntries.value.values.flatten() +
                                    syncViewModel.dependentMedicationEntries.value.values.flatten()
                    val entryMap = allEntries.associateBy { it.id }
                    val records = syncViewModel.remoteOwnMedicationRecords.value +
                                 syncViewModel.childrenMedicationRecords.value.values.flatten() +
                                 syncViewModel.dependentMedicationRecords.value.values.flatten()
                    val recordMap = records.associateBy { it.id }

                    newlyMarked.forEach { entryId ->
                        val entry = entryMap[entryId] ?: syncViewModel.getLocalMedicationEntry(entryId)
                        if (entry != null && entry.reminderEnabled) {
                            val medName = recordMap[entry.medicationId]?.name ?: ""
                            val personName = syncViewModel.getPersonName(entry.targetUid)
                            MedicationReminderScheduler.cancelAndScheduleNext(context, entry, medName, personName)
                        }
                    }
                }

                takenTodayIds.clear()
                takenTodayIds.addAll(currentTakenIds)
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
