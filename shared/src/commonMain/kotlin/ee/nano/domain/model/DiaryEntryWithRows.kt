package ee.nano.domain.model

import androidx.room3.Embedded
import androidx.room3.Relation

data class DiaryEntryWithRows(
    @Embedded
    val entry: DiaryEntry,

    @Relation(parentColumns = ["id"], entityColumns = ["diary_entry_id"])
    val symptoms: List<DiarySymptom>,

    @Relation(parentColumns = ["id"], entityColumns = ["diary_entry_id"])
    val allergens: List<AllergenEntry>,
)
