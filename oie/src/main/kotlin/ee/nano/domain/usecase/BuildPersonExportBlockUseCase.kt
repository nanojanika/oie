package ee.nano.domain.usecase

import ee.nano.util.DateUtils
import ee.nano.domain.model.statusOn
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationTakenFact
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.model.UserProfile
import ee.nano.domain.model.quickMarkLabelsByDate
import ee.nano.domain.model.symptomFeelingByDate
import ee.nano.domain.model.knownStamp
import ee.nano.domain.model.mergeLocalAndMirror
import ee.nano.domain.model.mergeLocalAndMirrorMedication
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.util.AppLanguage
import ee.nano.util.AppLog
import ee.nano.util.IClock
import ee.nano.util.AppStrings
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname
import kotlinx.coroutines.CancellationException

private const val TAG = "AnalysisDataViewModel"

class BuildPersonExportBlockUseCase(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val pendingCleanups: IPendingCleanupRepository,
    private val profileStore: IUserProfileRepository,
    private val personCache: IPersonCacheRepository,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val clock: IClock,
) {

    suspend operator fun invoke(
        key: String,
        startDate: String,
        endDate: String,
        monitoredSymptomIds: Set<Long>,
        lang: AppLanguage
    ): PersonExportBlock = when {
        key == "self" -> selfExportBlock(startDate, endDate, monitoredSymptomIds, lang)
        key.startsWith("child:") -> childExportBlock(key.removePrefix("child:"), startDate, endDate, monitoredSymptomIds, lang)
        key.startsWith("dependent:") -> dependentExportBlock(key.removePrefix("dependent:"), startDate, endDate, monitoredSymptomIds, lang)
        else -> PersonExportBlock(displayName = displayName(key, lang))
    }

    fun displayName(key: String, lang: AppLanguage): String = when {
        key == "self" -> selfExportName(profileStore.profileFlow.value, lang)
        key.startsWith("child:") -> key.removePrefix("child:").let { uid ->
            listedOrCachedName(uid, linkedChildrenData.linkedChildren.value.firstOrNull { it.uid == uid }?.nickname, NicknameKind.CHILD, lang)
        }
        key.startsWith("dependent:") -> key.removePrefix("dependent:").let { id ->
            listedOrCachedName(id, dependentsData.dependents.value.firstOrNull { it.id == id }?.nickname, NicknameKind.PERSON, lang)
        }
        else -> key
    }

    private fun listedOrCachedName(id: String, listed: String?, kind: NicknameKind, lang: AppLanguage): String {
        val named = listed?.takeIf { it.isNotBlank() } ?: personCache.getPersonName(id)?.takeIf { it.isNotBlank() }
        return when {
            named != null -> displayNickname(named, kind, lang)
            listed != null -> displayNickname(listed, kind, lang)
            else -> id
        }
    }

    private suspend fun selfExportBlock(startDate: String, endDate: String, activeSymptomIds: Set<Long>, lang: AppLanguage): PersonExportBlock {
        val catalogue = SyncedSymptomCatalogue(symptomCatalog.getAllSymptomsOnce(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val symptomMarkRecords = mergeLocalAndMirror(
            dayMarks.getSymptomMarksInRange(startDate, endDate, null),
            ownRemoteData.remoteOwnSymptomMarks.value,
            id = { it.id },
            updatedAt = { it.updatedAt.knownStamp() }
        ).filter { it.date in startDate..endDate }
        val combinedMarks = symptomMarkRecords.map { it.date }.toSet()

        val diaryDetails = mergeLocalAndMirror(
            localDiaryDetails(startDate, endDate, null),
            withoutPendingCleanups(ownRemoteData.remoteOwnDiaryDetails.value, null),
            id = { it.entry.id },
            updatedAt = { it.entry.updatedAt.knownStamp() }
        ).filter { it.entry.date in startDate..endDate }
        val ownEntries = diaryDetails.map { it.entry }

        val diarySymptomSources = listOf(catalogue.symptomsByDate(diaryDetails))
        val severityByDate = symptomFeelingByDate(diarySymptomSources, activeSymptomIds)
        val symptomsByDateLabel = symptomLabelsByDate(diarySymptomSources, activeSymptomIds, catalogue, lang)
        val combinedAllergens = allergensByDate(diaryDetails)

        val (medPeriods, medTaken) = medicationExport(
            mergeLocalAndMirrorMedication(
                MedicationLayer(medications.getAllMedicationEntriesOwn(), medications.getAllMedicationsOnce(null)),
                medications.getMedicationTakenLogsInRange(startDate, endDate, null),
                MedicationLayer(
                    ownRemoteData.remoteOwnMedicationEntries.value,
                    ownRemoteData.remoteOwnMedicationRecords.value
                ),
                ownRemoteData.remoteOwnMedicationTakenLogs.value
            ),
            startDate,
            endDate,
            DateUtils.today(clock)
        )

        val quickMarks = mergeLocalAndMirror(
            dayMarks.getQuickMarksInRange(startDate, endDate, null),
            ownRemoteData.remoteOwnQuickMarks.value,
            id = { it.id },
            updatedAt = { it.updatedAt.knownStamp() }
        ).filter { it.date in startDate..endDate }

        val stationIds = groupStationIdsByDate(
            ownEntries.map { it.date to it.stationId } +
                symptomMarkRecords.map { it.date to it.stationId } +
                quickMarks.map { it.date to it.stationId }
        )

        return PersonExportBlock(
            displayName = displayName("self", lang),
            symptomMarkedDates = combinedMarks,
            symptomSeverityByDate = severityByDate,
            markedDayDates = combinedMarks,
            symptomsByDate = symptomsByDateLabel,
            allergensByDate = combinedAllergens,
            quickMarksByDate = quickMarkLabelsByDate(quickMarks, lang),
            medicationPeriods = medPeriods,
            medicationTakenLogs = medTaken,
            stationIdsByDate = stationIds
        )
    }

    private suspend fun childExportBlock(uid: String, startDate: String, endDate: String, activeSymptomIds: Set<Long>, lang: AppLanguage): PersonExportBlock {
        val catalogue = SyncedSymptomCatalogue(symptomCatalog.getAllSymptomsOnce(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val markRecords = linkedChildrenData.childrenSymptomMarks.value[uid]
            ?.filter { it.date in startDate..endDate } ?: emptyList()
        val marks = markRecords.map { it.date }.toSet()
        
        val details = linkedChildrenData.childrenDiaryDetails.value[uid]
            ?.filter { it.entry.date in startDate..endDate } ?: emptyList()
        
        val diarySymptomSources = listOf(catalogue.symptomsByDate(details))
        val severity = symptomFeelingByDate(diarySymptomSources, activeSymptomIds)
        val symptomsByDate = symptomLabelsByDate(diarySymptomSources, activeSymptomIds, catalogue, lang)

        val allergens = details
            .flatMap { detail -> detail.allergens.map { detail.entry.date to AllergenEvent(it.name, it.severity) } }
            .groupBy({ it.first }, { it.second })

        val (medPeriods, medTaken) = medicationExport(
            MedicationLayer(
                linkedChildrenData.childrenMedicationEntries.value[uid].orEmpty(),
                linkedChildrenData.childrenMedicationRecords.value[uid].orEmpty()
            ) to linkedChildrenData.childrenMedicationTakenLogs.value[uid].orEmpty(),
            startDate,
            endDate,
            DateUtils.today(clock)
        )

        val quickMarks = linkedChildrenData.childrenQuickMarks.value[uid]
            ?.filter { it.date in startDate..endDate } ?: emptyList()

        return PersonExportBlock(
            displayName = displayName("child:$uid", lang),
            symptomMarkedDates = marks,
            symptomSeverityByDate = severity,
            markedDayDates = marks,
            symptomsByDate = symptomsByDate,
            allergensByDate = allergens,
            quickMarksByDate = quickMarkLabelsByDate(quickMarks, lang),
            medicationPeriods = medPeriods,
            medicationTakenLogs = medTaken,
            stationIdsByDate = groupStationIdsByDate(
                details.map { it.entry.date to it.entry.stationId } +
                    markRecords.map { it.date to it.stationId } +
                    quickMarks.map { it.date to it.stationId }
            )
        )
    }

    private suspend fun dependentExportBlock(id: String, startDate: String, endDate: String, activeSymptomIds: Set<Long>, lang: AppLanguage): PersonExportBlock {
        val markRecords = mergeLocalAndMirror(
            dayMarks.getSymptomMarksInRange(startDate, endDate, id),
            dependentsData.dependentSymptomMarks.value[id].orEmpty(),
            id = { it.id },
            updatedAt = { it.updatedAt.knownStamp() }
        ).filter { it.date in startDate..endDate }
        val marks = markRecords.map { it.date }.toSet()

        val details = mergeLocalAndMirror(
            localDiaryDetails(startDate, endDate, id),
            withoutPendingCleanups(dependentsData.dependentDiaryDetails.value[id].orEmpty(), id),
            id = { it.entry.id },
            updatedAt = { it.entry.updatedAt.knownStamp() }
        ).filter { it.entry.date in startDate..endDate }
        val catalogue = SyncedSymptomCatalogue(symptomCatalog.getAllSymptomsOnce(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val diarySymptomSources = listOf(catalogue.symptomsByDate(details))
        val severity = symptomFeelingByDate(diarySymptomSources, activeSymptomIds)
        val symptomsByDate = symptomLabelsByDate(diarySymptomSources, activeSymptomIds, catalogue, lang)
        val allergens = allergensByDate(details)
        val quickMarks = mergeLocalAndMirror(
            dayMarks.getQuickMarksInRange(startDate, endDate, id),
            dependentsData.dependentQuickMarks.value[id].orEmpty(),
            id = { it.id },
            updatedAt = { it.updatedAt.knownStamp() }
        ).filter { it.date in startDate..endDate }
        
        val (medPeriods, medTaken) = medicationExport(
            mergeLocalAndMirrorMedication(
                MedicationLayer(medications.getAllMedicationEntriesTarget(id), medications.getAllMedicationsOnce(id)),
                medications.getMedicationTakenLogsInRange(startDate, endDate, id),
                MedicationLayer(
                    dependentsData.dependentMedicationEntries.value[id].orEmpty(),
                    dependentsData.dependentMedicationRecords.value[id].orEmpty()
                ),
                dependentsData.dependentMedicationTakenLogs.value[id].orEmpty()
            ),
            startDate,
            endDate,
            DateUtils.today(clock)
        )

        return PersonExportBlock(
            displayName = displayName("dependent:$id", lang),
            symptomMarkedDates = marks,
            symptomSeverityByDate = severity,
            markedDayDates = marks,
            symptomsByDate = symptomsByDate,
            allergensByDate = allergens,
            quickMarksByDate = quickMarkLabelsByDate(quickMarks, lang),
            medicationPeriods = medPeriods,
            medicationTakenLogs = medTaken,
            stationIdsByDate = groupStationIdsByDate(
                details.map { it.entry.date to it.entry.stationId } +
                    markRecords.map { it.date to it.stationId } +
                    quickMarks.map { it.date to it.stationId }
            )
        )
    }

    private suspend fun localDiaryDetails(startDate: String, endDate: String, targetUid: String?): List<DiaryEntryWithDetails> {
        val symptoms = diaryEntries.getDiarySymptomsInRange(startDate, endDate, targetUid).groupBy { it.diaryEntryId }
        val allergens = diaryEntries.getAllergensInRange(startDate, endDate, targetUid).groupBy { it.diaryEntryId }
        return diaryEntries.getEntriesInRange(startDate, endDate, targetUid).map { entry ->
            DiaryEntryWithDetails(entry, symptoms[entry.id].orEmpty(), allergens[entry.id].orEmpty())
        }
    }

    private suspend fun withoutPendingCleanups(mirror: List<DiaryEntryWithDetails>, targetUid: String?): List<DiaryEntryWithDetails> {
        if (mirror.isEmpty()) return mirror
        val pendingIds = try {
            pendingCleanups.getPendingRemoteCleanups()
                .filter { it.kind == PendingRemoteCleanup.KIND_DIARY_ENTRY && it.targetUid == targetUid }
                .flatMap { listOf(it.loserId, it.survivorId) }
                .toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "pending remote cleanups unreadable", e)
            emptySet()
        }
        return if (pendingIds.isEmpty()) mirror else mirror.filterNot { it.entry.id in pendingIds }
    }
}

fun selfExportName(profile: UserProfile, lang: AppLanguage): String =
    listOf(profile.avatar, profile.nickname.ifBlank { AppStrings.get("oie.mine", lang) })
        .filter { it.isNotBlank() }
        .joinToString(" ")

private fun allergensByDate(details: List<DiaryEntryWithDetails>): Map<String, List<AllergenEvent>> =
    details.groupBy { it.entry.date }
        .mapValues { (_, ds) -> ds.flatMap { d -> d.allergens.map { AllergenEvent(it.name, it.severity) } } }
        .filterValues { it.isNotEmpty() }

private fun groupStationIdsByDate(pairs: List<Pair<String, Int>>): Map<String, Set<Int>> =
    pairs.groupBy({ it.first }, { it.second }).mapValues { (_, ids) -> ids.toSet() }

private fun medicationExport(
    medication: Pair<MedicationLayer, List<MedicationTakenLog>>,
    startDate: String,
    endDate: String,
    today: String
): Pair<List<MedicationPeriodDisplay>, List<MedicationTakenFact>> {
    val (layer, logs) = medication
    val records = layer.records.associateBy { it.id }
    val coursesById = HashMap<Long, MedicationEntry>()
    layer.entries.forEach { coursesById.putIfAbsent(it.remoteId ?: it.id, it) }
    layer.entries.forEach { coursesById.putIfAbsent(it.id, it) }
    val periods = layer.entries
        .filter { it.startDate <= endDate && (it.endDate == null || it.endDate >= startDate) }
        .mapNotNull { entry ->
            val record = records[entry.medicationId] ?: return@mapNotNull null
            MedicationPeriodDisplay(
                medicationName = record.name,
                isCustom = record.isCustom,
                category = record.category,
                startDate = entry.startDate,
                endDate = entry.endDate,
                status = entry.statusOn(today),
                reminderType = entry.reminderType,
                reminderIntervalDays = entry.reminderIntervalDays,
                reminderWeekdays = entry.reminderWeekdays
            )
        }
    val taken = logs
        .filter { it.date in startDate..endDate }
        .mapNotNull { log ->
            val entry = coursesById[log.medicationEntryId] ?: return@mapNotNull null
            val record = records[entry.medicationId] ?: return@mapNotNull null
            MedicationTakenFact(date = log.date, medicationName = record.name, takenByUid = log.takenByUid, isCustom = record.isCustom)
        }
    return periods to taken
}

private fun symptomLabelsByDate(
    sources: List<Map<String, List<DiarySymptom>>>,
    monitoredIds: Set<Long>,
    catalogue: SyncedSymptomCatalogue,
    lang: AppLanguage
): Map<String, List<String>> {
    val recordsById = catalogue.all.associateBy { it.id }
    return sources
        .flatMap { it.entries }
        .groupBy({ it.key }, { it.value })
        .mapValues { (_, lists) ->
            lists.flatten()
                .filter { monitoredIds.isEmpty() || it.symptomId in monitoredIds }
                .mapNotNull { s -> recordsById[s.symptomId]?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" } }
                .distinct()
        }
        .filterValues { it.isNotEmpty() }
}
