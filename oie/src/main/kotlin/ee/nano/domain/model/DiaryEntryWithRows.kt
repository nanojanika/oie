package ee.nano.domain.model

import androidx.room.Embedded
import androidx.room.Relation

data class DiaryEntryWithRows(
    @Embedded val entry: DiaryEntry,

    @Relation(parentColumn = "id", entityColumn = "diary_entry_id")
    val symptoms: List<DiarySymptom>,

    @Relation(parentColumn = "id", entityColumn = "diary_entry_id")
    val allergens: List<AllergenEntry>,
)
