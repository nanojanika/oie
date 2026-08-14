package ee.nano.notification

import android.content.Context
import android.util.Log
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.sync.SyncViewModel
import ee.nano.util.DateUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

internal enum class MedicationSubjectKind { OWN, CHILD, DEPENDENT }

internal data class ScopedMedicationEntryId(
    val subjectKind: MedicationSubjectKind,
    val subjectUid: String,
    val canonicalEntryId: Long
)

internal data class TakenStateChange(
    val newlyMarked: Set<ScopedMedicationEntryId>,
    val newlyUnmarked: Set<ScopedMedicationEntryId>,
    val dayChanged: Boolean
)

internal class DateScopedTakenCache(initialDate: String) {
    private var date = initialDate
    private var ids = emptySet<ScopedMedicationEntryId>()

    @Synchronized
    fun update(newDate: String, currentIds: Set<ScopedMedicationEntryId>): TakenStateChange {
        val dayChanged = newDate != date
        val change = TakenStateChange(
            newlyMarked = if (dayChanged) currentIds else currentIds - ids,
            newlyUnmarked = if (dayChanged) emptySet() else ids - currentIds,
            dayChanged = dayChanged
        )
        date = newDate
        ids = currentIds
        return change
    }

    @Synchronized
    fun contains(id: ScopedMedicationEntryId): Boolean = id in ids
}

private data class ReminderContext(
    val subjectKind: MedicationSubjectKind,
    val subjectUid: String,
    val reminderTargetUid: String?,
    val entries: List<MedicationEntry>,
    val records: Map<Long, MedicationRecord>,
    val personName: String?
)

class ReminderSyncManager(
    private val context: Context,
    private val syncViewModel: SyncViewModel,
    private val scope: CoroutineScope,
    private val todayProvider: () -> String = DateUtils::today,
    private val dayCheckIntervalMillis: Long = 60_000L
) {
    private val tag = "ReminderSyncManager"
    private val currentDay = MutableStateFlow(todayProvider())
    private val takenCache = DateScopedTakenCache(currentDay.value)

    fun start() {
        scope.launch {
            while (true) {
                delay(dayCheckIntervalMillis)
                val today = todayProvider()
                if (today != currentDay.value) {
                    Log.i(tag, "New day detected: $today (was ${currentDay.value}). Resetting reminder window.")
                    takenCache.update(today, emptySet())
                    currentDay.value = today
                    MedicationReminderScheduler.rescheduleAllReminders(context)
                }
            }
        }

        scope.launch {
            combine(
                syncViewModel.remoteOwnMedicationEntries,
                syncViewModel.remoteOwnMedicationRecords,
                syncViewModel.activeProfile,
                syncViewModel.currentUid,
                currentDay
            ) { entries, records, profile, uid, _ ->
                ReminderContext(MedicationSubjectKind.OWN, uid.orEmpty(), null, entries, records.associateBy { it.id }, profile.nickname)
            }.collect { syncReminders(it) }
        }

        scope.launch {
            combine(
                syncViewModel.childrenMedicationEntries,
                syncViewModel.childrenMedicationRecords,
                syncViewModel.linkedChildren,
                currentDay
            ) { entryMap, recordMap, children, _ ->
                val names = children.associate { it.uid to it.nickname }
                entryMap.map { (uid, entries) ->
                    ReminderContext(MedicationSubjectKind.CHILD, uid, uid, entries, recordMap[uid].orEmpty().associateBy { it.id }, names[uid])
                }
            }.collect { contexts -> contexts.forEach(::syncReminders) }
        }

        scope.launch {
            combine(
                syncViewModel.dependentMedicationEntries,
                syncViewModel.dependentMedicationRecords,
                syncViewModel.dependents,
                currentDay
            ) { entryMap, recordMap, dependents, _ ->
                val names = dependents.associate { it.id to it.nickname }
                entryMap.map { (id, entries) ->
                    ReminderContext(MedicationSubjectKind.DEPENDENT, id, id, entries, recordMap[id].orEmpty().associateBy { it.id }, names[id])
                }
            }.collect { contexts -> contexts.forEach(::syncReminders) }
        }

        scope.launch {
            combine(
                syncViewModel.remoteOwnMedicationTakenLogs,
                syncViewModel.childrenMedicationTakenLogs,
                syncViewModel.dependentMedicationTakenLogs,
                syncViewModel.currentUid,
                currentDay
            ) { ownLogs, childLogs, dependentLogs, ownUid, day ->
                buildSet {
                    addTakenIds(MedicationSubjectKind.OWN, ownUid.orEmpty(), ownLogs, day)
                    childLogs.forEach { (uid, logs) -> addTakenIds(MedicationSubjectKind.CHILD, uid, logs, day) }
                    dependentLogs.forEach { (id, logs) -> addTakenIds(MedicationSubjectKind.DEPENDENT, id, logs, day) }
                } to day
            }.collect { (currentIds, day) ->
                val change = takenCache.update(day, currentIds)
                if (change.newlyUnmarked.isNotEmpty()) {
                    Log.d(tag, "Medications unmarked via sync: ${change.newlyUnmarked}. Re-scheduling.")
                    change.newlyUnmarked.forEach { key ->
                        resolveReminder(key)?.let { (entry, record, personName) ->
                            if (entry.isReminderDueOn(day)) {
                                MedicationReminderScheduler.scheduleReminder(
                                    context, entry, record?.name.orEmpty(), personName
                                )
                            }
                        }
                    }
                }

                if (change.newlyMarked.isNotEmpty()) {
                    Log.d(tag, "Medications marked via sync: ${change.newlyMarked}. Cancelling today's reminders.")
                    change.newlyMarked.forEach { key ->
                        resolveReminder(key)?.let { (entry, record, personName) ->
                            if (entry.isReminderDueOn(day)) {
                                MedicationReminderScheduler.cancelAndScheduleNext(
                                    context, entry, record?.name.orEmpty(), personName
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun MutableSet<ScopedMedicationEntryId>.addTakenIds(
        subjectKind: MedicationSubjectKind,
        subjectUid: String,
        logs: List<MedicationTakenLog>,
        day: String
    ) {
        logs.asSequence()
            .filter { it.date == day }
            .mapTo(this) { ScopedMedicationEntryId(subjectKind, subjectUid, it.medicationEntryId) }
    }

    private fun syncReminders(reminderContext: ReminderContext) {
        reminderContext.entries
            .filter { it.reminderEnabled && it.status != MedicationStatus.COMPLETED }
            .filterNot {
                takenCache.contains(
                    ScopedMedicationEntryId(
                        reminderContext.subjectKind,
                        reminderContext.subjectUid,
                        it.remoteId ?: it.id
                    )
                )
            }
            .forEach { entry ->
                val scopedEntry = entry.withReminderTarget(reminderContext.reminderTargetUid)
                MedicationReminderScheduler.scheduleReminder(
                    context,
                    scopedEntry,
                    reminderContext.records[entry.medicationId]?.name.orEmpty(),
                    reminderContext.personName
                )
                Log.d(tag, "Synced remote reminder for ${reminderContext.personName ?: "self"} at ${entry.reminderTime}")
            }
    }

    private suspend fun resolveReminder(
        key: ScopedMedicationEntryId
    ): Triple<MedicationEntry, MedicationRecord?, String?>? {
        val reminderContext = allReminderContexts().firstOrNull {
            it.subjectKind == key.subjectKind && it.subjectUid == key.subjectUid
        }
            ?: return null
        val remoteEntry = reminderContext.entries.firstOrNull { (it.remoteId ?: it.id) == key.canonicalEntryId }
            ?: return null
        val localEntry = syncViewModel.getLocalMedicationEntryByRemoteId(key.canonicalEntryId)
            ?.takeIf { it.targetUid == key.subjectUid || key.subjectUid == syncViewModel.currentUid.value }
        val entry = (localEntry ?: remoteEntry).withReminderTarget(reminderContext.reminderTargetUid)
        return Triple(entry, reminderContext.records[remoteEntry.medicationId], reminderContext.personName)
    }

    private fun allReminderContexts(): List<ReminderContext> {
        val ownUid = syncViewModel.currentUid.value.orEmpty()
        val own = ReminderContext(
            MedicationSubjectKind.OWN,
            ownUid,
            null,
            syncViewModel.remoteOwnMedicationEntries.value,
            syncViewModel.remoteOwnMedicationRecords.value.associateBy { it.id },
            syncViewModel.activeProfile.value.nickname
        )
        val childNames = syncViewModel.linkedChildren.value.associate { it.uid to it.nickname }
        val children = syncViewModel.childrenMedicationEntries.value.map { (uid, entries) ->
            ReminderContext(
                MedicationSubjectKind.CHILD,
                uid,
                uid,
                entries,
                syncViewModel.childrenMedicationRecords.value[uid].orEmpty().associateBy { it.id },
                childNames[uid]
            )
        }
        val dependentNames = syncViewModel.dependents.value.associate { it.id to it.nickname }
        val dependents = syncViewModel.dependentMedicationEntries.value.map { (id, entries) ->
            ReminderContext(
                MedicationSubjectKind.DEPENDENT,
                id,
                id,
                entries,
                syncViewModel.dependentMedicationRecords.value[id].orEmpty().associateBy { it.id },
                dependentNames[id]
            )
        }
        return listOf(own) + children + dependents
    }
}

private fun MedicationEntry.isReminderDueOn(date: String): Boolean =
    reminderEnabled && status != MedicationStatus.COMPLETED && isActiveOnDate(date)

internal fun MedicationEntry.withReminderTarget(targetUid: String?): MedicationEntry =
    targetUid?.let { copy(targetUid = it) } ?: this
