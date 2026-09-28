package ee.nano.domain.model



import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "diary_symptoms",
    primaryKeys = ["diary_entry_id", "symptom_id"],
    foreignKeys = [
        ForeignKey(
            entity = DiaryEntry::class,
            parentColumns = ["id"],
            childColumns = ["diary_entry_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SymptomRecord::class,
            parentColumns = ["id"],
            childColumns = ["symptom_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("diary_entry_id"), Index("symptom_id")]
)
data class DiarySymptom(
    @ColumnInfo(name = "diary_entry_id") val diaryEntryId: Long,
    @ColumnInfo(name = "symptom_id")     val symptomId: Long,
    @ColumnInfo(name = "severity")       val severity: Int? = null
)
