package ee.nano.data.local

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiarySymptom

object DayRecordMerge {

    fun notes(notes: List<String>): String =
        notes.flatMap { it.split('\n') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")

    fun severity(a: Int?, b: Int?): Int? = when {
        a == null -> b
        b == null -> a
        else -> maxOf(a, b)
    }

    fun symptoms(rows: List<DiarySymptom>, survivorId: Long): List<DiarySymptom> =
        rows.groupBy { it.symptomId }.map { (symptomId, same) ->
            DiarySymptom(survivorId, symptomId, same.map { it.severity }.reduce(::severity))
        }

    fun allergens(rows: List<AllergenEntry>, survivorId: Long): List<AllergenEntry> =
        rows.groupBy { it.name.trim() to it.category }.map { (_, same) ->
            same.maxBy { it.severity }.copy(diaryEntryId = survivorId)
        }
}
