package ee.nano.domain.analysis

import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom

fun <K> symptomDayEntries(
    entries: Collection<DiaryEntry>,
    diarySymptoms: Collection<DiarySymptom>,
    keyOf: (DiaryEntry) -> K
): Map<K, List<DiaryEntry>> {
    val entryIdsWithSymptom = diarySymptoms.mapTo(HashSet()) { it.diaryEntryId }
    return entries.filter { it.id in entryIdsWithSymptom }.groupBy(keyOf)
}
