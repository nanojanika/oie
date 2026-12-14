package ee.nano.ui.diary

import ee.nano.domain.model.isSameRecord
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.UserProfile
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.util.DateUtils

internal data class SyncedPersonMaps(
    val symptomMarks: Map<String, List<SymptomMark>> = emptyMap(),
    val diaryDetails: Map<String, List<DiaryEntryWithDetails>> = emptyMap(),
    val quickMarks: Map<String, List<QuickMark>> = emptyMap(),
    val medicationEntries: Map<String, List<MedicationEntry>> = emptyMap(),
    val medicationRecords: Map<String, List<MedicationRecord>> = emptyMap(),
    val medicationTakenLogs: Map<String, List<MedicationTakenLog>> = emptyMap()
)

internal data class OwnSyncedRows(
    val symptomMarks: List<SymptomMark> = emptyList(),
    val diaryDetails: List<DiaryEntryWithDetails> = emptyList(),
    val quickMarks: List<QuickMark> = emptyList(),
    val medicationEntries: List<MedicationEntry> = emptyList(),
    val medicationRecords: List<MedicationRecord> = emptyList(),
    val medicationTakenLogs: List<MedicationTakenLog> = emptyList()
)

internal data class CalendarSyncedInputs(
    val context: SelectedAppContext = SelectedAppContext(),
    val profile: UserProfile = UserProfile(),
    val linkedChildren: List<LinkedChild> = emptyList(),
    val linkedChildrenLoaded: Boolean = true,
    val dependents: List<DependentPerson> = emptyList(),
    val own: OwnSyncedRows = OwnSyncedRows(),
    val children: SyncedPersonMaps = SyncedPersonMaps(),
    val dependentRows: SyncedPersonMaps = SyncedPersonMaps(),
    val writeRejected: Boolean = false,
    val linkedParents: List<LinkedParent> = emptyList(),
    val childrenLinkedParents: Map<String, List<LinkedParent>> = emptyMap()
)

internal data class CalendarLocalInputs(
    val calendarState: CalendarUiState = CalendarUiState.Loading,
    val selectedDay: DiaryInitialData? = null,
    val allSymptoms: List<SymptomRecord> = emptyList(),
    val customIcons: List<CustomIcon> = emptyList(),
    val allMedications: List<MedicationRecord> = emptyList(),
    val allMedicationEntries: List<MedicationEntry> = emptyList(),
    val takenEntryIdsToday: Set<Long> = emptySet(),
    val currentDay: String = "",
    val localQuickMarkIds: Set<Long> = emptySet(),
    val localMarkedDates: Set<String> = emptySet(),
    val localMarks: List<SymptomMark> = emptyList(),
    val headerExpanded: Boolean = false,
    val medicationTakenLogs: List<MedicationTakenLog> = emptyList(),
    val takenTodayBy: Map<Long, String?> = emptyMap()
)

internal data class ShownPerson(val childUid: String?, val dependentId: String?) {
    val targetUid: String? get() = childUid ?: dependentId

    companion object {
        fun of(target: PersonTarget): ShownPerson = when (target) {
            PersonTarget.Self -> ShownPerson(null, null)
            is PersonTarget.LinkedChild -> ShownPerson(target.uid, null)
            is PersonTarget.ManagedDependent -> ShownPerson(null, target.id)
        }
    }
}

internal class LastResult<K, V>(private val compute: (K) -> V) {
    private var last: Pair<K, V>? = null

    operator fun invoke(key: K): V {
        last?.let { (k, v) -> if (k == key) return v }
        return compute(key).also { last = key to it }
    }
}

internal class CalendarStateCaches {
    val medicationLayer = LastResult<Pair<MedicationLayer, MedicationLayer>, MedicationLayer> { (local, synced) ->
        mergeMedicationLayers(local, synced)
    }
    val recordMap = LastResult<List<MedicationRecord>, Map<Long, MedicationRecord>> { records -> records.associateBy { it.id } }
    val localEntryIds = LastResult<List<MedicationEntry>, Set<Long>> { entries -> entries.map { it.id }.toSet() }
    val medicationDates = LastResult<Pair<List<MedicationEntry>, String>, List<String>> { (entries, today) -> activeMedicationDates(entries, today) }
}

internal fun buildCalendarSectionState(
    synced: CalendarSyncedInputs,
    local: CalendarLocalInputs,
    caches: CalendarStateCaches = CalendarStateCaches()
): CalendarSectionState {
    val person = ShownPerson.of(synced.context.activePerson)
    val useRemoteOwnData = person.targetUid == null
    val readOnlyReason = resolveDiaryReadOnlyReason(
        synced.profile.isInactive, person.childUid, synced.linkedChildren, synced.linkedChildrenLoaded
    )
    return CalendarSectionState(
        calendarState = local.calendarState,
        selectedDay = local.selectedDay,
        isInactive = readOnlyReason != DiaryReadOnlyReason.None,
        isSymptomTabReadOnly = readOnlyReason != DiaryReadOnlyReason.None,
        activeTargetUid = person.targetUid,
        activeTargetName = shownPersonName(person, synced),
        showOwnData = synced.context.activePerson == PersonTarget.Self,
        remoteOwnSymptomDates = if (useRemoteOwnData) synced.own.symptomMarks.filter { it.marked }.map { it.date }.toSet() else emptySet(),
        rawRemoteOwnSymptomMarks = synced.own.symptomMarks,
        currentDay = local.currentDay,
        headerExpanded = local.headerExpanded,
        useRemoteOwnData = useRemoteOwnData,
        selectedChildUid = person.childUid,
        selectedDependentId = person.dependentId,
        localMarkedDates = local.localMarkedDates,
        localMarks = local.localMarks,
        medicationTakenLogs = local.medicationTakenLogs,
        allSymptoms = local.allSymptoms,
        customIcons = local.customIcons,
        linkedChildren = synced.linkedChildren,
        dependents = synced.dependents,
        activeProfile = synced.profile,
        selectedContext = synced.context,
        readOnlyReason = readOnlyReason,
        writeRejected = synced.writeRejected,
        entryAuthors = EntryAuthors.of(
            synced.profile.firebaseUid, synced.profile.nickname, synced.linkedChildren,
            synced.linkedParents + person.childUid?.let { synced.childrenLinkedParents[it] }.orEmpty()
        )
    )
        .withActiveRemote(person, useRemoteOwnData, synced, local)
        .withMedication(person, useRemoteOwnData, synced, local, caches)
}

private fun CalendarSectionState.withActiveRemote(
    person: ShownPerson,
    useRemoteOwnData: Boolean,
    synced: CalendarSyncedInputs,
    local: CalendarLocalInputs
): CalendarSectionState {
    val roomEntries = (local.calendarState as? CalendarUiState.Ready)?.entries.orEmpty().associateBy { it.id }
    fun List<DiaryEntryWithDetails>.withoutRoomCopies() =
        filterNot { detail -> roomEntries[detail.entry.id]?.let { isSameRecord(it, detail.entry) } == true }
    val active = resolveActiveRemoteRecords(
        selectedChildUid = person.childUid,
        selectedDependentId = person.dependentId,
        useRemoteOwnData = useRemoteOwnData,
        childrenSymptomMarks = synced.children.symptomMarks,
        dependentSymptomMarks = synced.dependentRows.symptomMarks,
        childrenDiaryDetails = synced.children.diaryDetails.mapValues { (_, details) -> details.withoutRoomCopies() },
        dependentDiaryDetails = synced.dependentRows.diaryDetails.mapValues { (_, details) -> details.withoutRoomCopies() },
        childrenQuickMarks = synced.children.quickMarks,
        dependentQuickMarks = synced.dependentRows.quickMarks,
        ownDiaryDetails = synced.own.diaryDetails.withoutRoomCopies(),
        ownQuickMarks = synced.own.quickMarks,
        allSymptoms = local.allSymptoms,
        localQuickMarkIds = local.localQuickMarkIds
    )
    return copy(
        activeChildSymptomMarks = active.symptomMarks,
        activeRemoteDiaryDates = active.diaryDates,
        activeRemoteSymptomIconsByDate = active.symptomIconsByDate,
        activeRemoteQuickMarksByDate = active.quickMarksByDate,
        activeRemoteDiaryDetails = active.diaryDetails,
        activeRemoteQuickMarks = active.quickMarks
    )
}

private fun CalendarSectionState.withMedication(
    person: ShownPerson,
    useRemoteOwnData: Boolean,
    synced: CalendarSyncedInputs,
    local: CalendarLocalInputs,
    caches: CalendarStateCaches
): CalendarSectionState {
    val remote = shownRemoteMedication(person, useRemoteOwnData, synced)
    val merged = caches.medicationLayer(
        MedicationLayer(local.allMedicationEntries, local.allMedications) to syncedMedicationLayer(person, synced)
    )
    return copy(
        activeRemoteMedicationEntries = remote.entries,
        activeRemoteMedicationRecords = remote.records,
        activeRemoteMedicationTakenLogs = remote.takenLogs,
        mergedEntries = merged.entries,
        mergedMedications = merged.records,
        mergedRemoteRecordMap = caches.recordMap(merged.records),
        localEntryIds = caches.localEntryIds(local.allMedicationEntries),
        mergedTakenIds = local.takenEntryIdsToday +
            resolveTakenEntryIds(logs = remote.takenLogs, entries = merged.entries, date = local.currentDay),
        allMedicationDates = caches.medicationDates(merged.entries to local.currentDay),
        doseTakers = DoseTakers(local.currentDay, local.takenTodayBy, local.medicationTakenLogs, remote.takenLogs, merged.entries)
    )
}

private class ShownRemoteMedication(
    val entries: List<MedicationEntry>,
    val records: List<MedicationRecord>,
    val takenLogs: List<MedicationTakenLog>
)

private fun shownRemoteMedication(person: ShownPerson, useRemoteOwnData: Boolean, synced: CalendarSyncedInputs): ShownRemoteMedication =
    when {
        person.childUid != null -> synced.children.medicationOf(person.childUid)
        person.dependentId != null -> synced.dependentRows.medicationOf(person.dependentId)
        useRemoteOwnData -> with(synced.own) { ShownRemoteMedication(medicationEntries, medicationRecords, medicationTakenLogs) }
        else -> ShownRemoteMedication(emptyList(), emptyList(), emptyList())
    }

private fun SyncedPersonMaps.medicationOf(key: String) = ShownRemoteMedication(
    medicationEntries[key].orEmpty(), medicationRecords[key].orEmpty(), medicationTakenLogs[key].orEmpty()
)

private fun syncedMedicationLayer(person: ShownPerson, synced: CalendarSyncedInputs): MedicationLayer = when {
    person.childUid != null -> synced.children.medicationOf(person.childUid).let { MedicationLayer(it.entries, it.records) }
    person.dependentId != null -> synced.dependentRows.medicationOf(person.dependentId).let { MedicationLayer(it.entries, it.records) }
    else -> MedicationLayer(synced.own.medicationEntries, synced.own.medicationRecords)
}

private fun shownPersonName(person: ShownPerson, synced: CalendarSyncedInputs): String = when {
    person.childUid != null -> synced.linkedChildren.find { it.uid == person.childUid }?.nickname.orEmpty()
    person.dependentId != null -> synced.dependents.find { it.id == person.dependentId }?.nickname.orEmpty()
    else -> synced.profile.nickname
}

private const val DAYS_EITHER_SIDE = 365

private fun activeMedicationDates(entries: List<MedicationEntry>, today: String): List<String> {
    if (entries.isEmpty() || today.isBlank()) return emptyList()
    val futureCap = DateUtils.addDays(today, DAYS_EITHER_SIDE)
    val pastCap = DateUtils.addDays(today, -DAYS_EITHER_SIDE)
    return entries.flatMap { entry ->
        val end = entry.endDate ?: futureCap
        val start = if (entry.startDate < pastCap) pastCap else entry.startDate
        DateUtils.generateDateSequence(start, end)
            .filter { entry.isActiveOnDate(it) }
            .toList()
    }.distinct().sorted()
}

internal fun resolveDiaryReadOnlyReason(
    ownInactive: Boolean,
    selectedChildUid: String?,
    linkedChildren: List<LinkedChild>,
    linkedChildrenLoaded: Boolean = true
): DiaryReadOnlyReason {
    if (ownInactive) return DiaryReadOnlyReason.OwnAccountInactive
    if (selectedChildUid == null) return DiaryReadOnlyReason.None
    if (!linkedChildrenLoaded) return DiaryReadOnlyReason.ChildLoading
    val child = linkedChildren.find { it.uid == selectedChildUid } ?: return DiaryReadOnlyReason.ChildNotLinked
    return if (child.isInactive) DiaryReadOnlyReason.ChildInactive(child.nickname)
    else DiaryReadOnlyReason.None
}

internal fun CalendarSectionState.syncedDayRows(): SyncedDayRows = SyncedDayRows(
    ownerUid = activeTargetUid,
    diaryDetails = activeRemoteDiaryDetails,
    quickMarks = activeRemoteQuickMarks,
    medicationEntries = activeRemoteMedicationEntries,
    medicationRecords = activeRemoteMedicationRecords
)
