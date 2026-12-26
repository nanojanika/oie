package ee.nano.domain.usecase

import ee.nano.util.DateUtils
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.util.AppLanguage
import ee.nano.util.IClock
import ee.nano.util.AppStrings
import ee.nano.util.NicknameKind
import ee.nano.util.NicknameKind.CHILD
import ee.nano.util.NicknameKind.PERSON
import ee.nano.util.displayNickname

class BuildPersonExportBlockUseCase(
    private val reader: PersonRecordsReader,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val profileStore: IUserProfileRepository,
    private val personCache: IPersonCacheRepository,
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
        val catalog = symptomCatalog.getAllSymptomsOnce()
        val records = when {
            key == "self" -> reader.self(startDate, endDate, catalog)
            key.startsWith("child:") -> childMirror(key.removePrefix("child:"))
            key.startsWith("dependent:") -> reader.dependent(key.removePrefix("dependent:"), startDate, endDate, catalog)
            else -> return PersonExportBlock(displayName = displayName(key, lang))
        }
        val catalogue = SyncedSymptomCatalogue(catalog, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        return records.toExportBlock(displayName(key, lang), startDate..endDate, DateUtils.today(clock), catalogue, monitoredSymptomIds, lang)
    }

    fun displayName(key: String, lang: AppLanguage): String = when {
        key == "self" -> selfExportName(profileStore.profileFlow.value, lang)
        key.startsWith("child:") -> key.removePrefix("child:").let { uid ->
            val listed = linkedChildrenData.linkedChildren.value.firstOrNull { it.uid == uid }
            withAvatar(listed?.avatar, listedOrCachedName(uid, listed?.nickname, CHILD, lang))
        }
        key.startsWith("dependent:") -> key.removePrefix("dependent:").let { id ->
            val listed = dependentsData.dependents.value.firstOrNull { it.id == id }
            withAvatar(listed?.avatar, listedOrCachedName(id, listed?.nickname, PERSON, lang))
        }
        else -> key
    }

    private fun withAvatar(avatar: String?, name: String): String =
        listOfNotNull(avatar?.takeIf { it.isNotBlank() }, name).joinToString(" ")

    fun displayNames(keys: Collection<String>, lang: AppLanguage): List<String> =
        numberRepeatedNames(keys.map { displayName(it, lang) })

    private fun listedOrCachedName(id: String, listed: String?, kind: NicknameKind, lang: AppLanguage): String {
        val named = listed?.takeIf { it.isNotBlank() } ?: personCache.getPersonName(id)?.takeIf { it.isNotBlank() }
        return displayNickname(named, kind, lang)
    }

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
}

fun selfExportName(profile: UserProfile, lang: AppLanguage): String =
    listOf(profile.avatar, profile.nickname.ifBlank { AppStrings.get("pollen.mine", lang) })
        .filter { it.isNotBlank() }
        .joinToString(" ")

internal fun numberRepeatedNames(names: List<String>): List<String> {
    val counts = names.groupingBy { it }.eachCount()
    val taken = names.toMutableSet()
    val next = mutableMapOf<String, Int>()
    return names.map { name ->
        if (counts.getValue(name) < 2) return@map name
        var n = next[name] ?: 0
        var numbered: String
        do {
            n++
            numbered = "$name $n"
        } while (numbered in taken)
        next[name] = n
        taken += numbered
        numbered
    }
}
