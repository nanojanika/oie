package ee.nano.ui.diary

import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord

data class ActiveRemoteRecords(
    val symptomMarks: List<SymptomMark> = emptyList(),
    val diaryDetails: List<DiaryEntryWithDetails> = emptyList(),
    val diaryDates: Set<String> = emptySet(),
    val symptomIconsByDate: Map<String, List<String>> = emptyMap()
)

fun resolveActiveRemoteRecords(
    selectedChildUid: String?,
    selectedDependentId: String?,
    useRemoteOwnData: Boolean,
    childrenSymptomMarks: Map<String, List<SymptomMark>>,
    dependentSymptomMarks: Map<String, List<SymptomMark>>,
    childrenDiaryDetails: Map<String, List<DiaryEntryWithDetails>>,
    dependentDiaryDetails: Map<String, List<DiaryEntryWithDetails>>,
    ownDiaryDetails: List<DiaryEntryWithDetails>,
    allSymptoms: List<SymptomRecord>
): ActiveRemoteRecords {
    val symptomMarks = when {
        selectedChildUid != null    -> childrenSymptomMarks[selectedChildUid].orEmpty()
        selectedDependentId != null -> dependentSymptomMarks[selectedDependentId].orEmpty()
        else                        -> emptyList()
    }
    val diaryDetails = when {
        selectedChildUid != null    -> childrenDiaryDetails[selectedChildUid].orEmpty()
        selectedDependentId != null -> dependentDiaryDetails[selectedDependentId].orEmpty()
        useRemoteOwnData            -> ownDiaryDetails
        else                        -> emptyList()
    }
    val iconsById = allSymptoms.associate { it.id to it.icon }
    val symptomIconsByDate = diaryDetails
        .flatMap { detail ->
            val recordIcons = detail.symptomRecords.associate { it.id to it.icon }
            detail.symptoms.mapNotNull { symptom ->
                val icon = (if (symptom.symptomId in recordIcons) recordIcons[symptom.symptomId] else iconsById[symptom.symptomId])
                    ?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                detail.entry.date to icon
            }
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, icons) -> icons.distinct() }
    return ActiveRemoteRecords(
        symptomMarks = symptomMarks,
        diaryDetails = diaryDetails,
        diaryDates = diaryDetails.map { it.entry.date }.toSet(),
        symptomIconsByDate = symptomIconsByDate
    )
}
