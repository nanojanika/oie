package ee.nano.domain.usecase

import ee.nano.util.DateUtils
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.model.UserProfile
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
    ): PersonExportBlock {
        val records = when {
            key == "self" -> localWithMirror(null, ownMirror(), startDate, endDate)
            key.startsWith("child:") -> childMirror(key.removePrefix("child:"))
            key.startsWith("dependent:") -> key.removePrefix("dependent:").let { id -> localWithMirror(id, dependentMirror(id), startDate, endDate) }
            else -> return PersonExportBlock(displayName = displayName(key, lang))
        }
        val catalogue = SyncedSymptomCatalogue(symptomCatalog.getAllSymptomsOnce(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        return records.toExportBlock(displayName(key, lang), startDate..endDate, DateUtils.today(clock), catalogue, monitoredSymptomIds, lang)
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

    private suspend fun localWithMirror(targetUid: String?, mirror: PersonRecords, startDate: String, endDate: String): PersonRecords {
        val courses = if (targetUid == null) medications.getAllMedicationEntriesOwn() else medications.getAllMedicationEntriesTarget(targetUid)
        val local = PersonRecords(
            symptomMarks = dayMarks.getSymptomMarksInRange(startDate, endDate, targetUid),
            diaryDetails = localDiaryDetails(startDate, endDate, targetUid),
            quickMarks = dayMarks.getQuickMarksInRange(startDate, endDate, targetUid),
            medication = MedicationLayer(courses, medications.getAllMedicationsOnce(targetUid)),
            takenLogs = medications.getMedicationTakenLogsInRange(startDate, endDate, targetUid)
        )
        return local.mergedWith(mirror.copy(diaryDetails = withoutPendingCleanups(mirror.diaryDetails, targetUid)))
    }

    private fun ownMirror() = PersonRecords(
        symptomMarks = ownRemoteData.remoteOwnSymptomMarks.value,
        diaryDetails = ownRemoteData.remoteOwnDiaryDetails.value,
        quickMarks = ownRemoteData.remoteOwnQuickMarks.value,
        medication = MedicationLayer(ownRemoteData.remoteOwnMedicationEntries.value, ownRemoteData.remoteOwnMedicationRecords.value),
        takenLogs = ownRemoteData.remoteOwnMedicationTakenLogs.value
    )

    private fun childMirror(uid: String) = PersonRecords(
        symptomMarks = linkedChildrenData.childrenSymptomMarks.value[uid].orEmpty(),
        diaryDetails = linkedChildrenData.childrenDiaryDetails.value[uid].orEmpty(),
        quickMarks = linkedChildrenData.childrenQuickMarks.value[uid].orEmpty(),
        medication = MedicationLayer(
            linkedChildrenData.childrenMedicationEntries.value[uid].orEmpty(),
            linkedChildrenData.childrenMedicationRecords.value[uid].orEmpty()
        ),
        takenLogs = linkedChildrenData.childrenMedicationTakenLogs.value[uid].orEmpty()
    )

    private fun dependentMirror(id: String) = PersonRecords(
        symptomMarks = dependentsData.dependentSymptomMarks.value[id].orEmpty(),
        diaryDetails = dependentsData.dependentDiaryDetails.value[id].orEmpty(),
        quickMarks = dependentsData.dependentQuickMarks.value[id].orEmpty(),
        medication = MedicationLayer(
            dependentsData.dependentMedicationEntries.value[id].orEmpty(),
            dependentsData.dependentMedicationRecords.value[id].orEmpty()
        ),
        takenLogs = dependentsData.dependentMedicationTakenLogs.value[id].orEmpty()
    )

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
