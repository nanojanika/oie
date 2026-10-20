package ee.nano.domain.analysis

import ee.nano.domain.model.DiaryEntry

fun <K> symptomDayEntries(entries: Collection<DiaryEntry>, keyOf: (DiaryEntry) -> K): Map<K, List<DiaryEntry>> =
    entries.groupBy(keyOf)
