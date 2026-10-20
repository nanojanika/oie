package ee.nano.domain.model

import ee.nano.domain.enum.AllergenCategory

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "allergen_entries",
    foreignKeys = [
        ForeignKey(
            entity = DiaryEntry::class,
            parentColumns = ["id"],
            childColumns = ["diary_entry_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("diary_entry_id")]
)
data class AllergenEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "diary_entry_id") val diaryEntryId: Long,
    @ColumnInfo(name = "name")           val name: String,
    @ColumnInfo(name = "category")       val category: AllergenCategory,
    @ColumnInfo(name = "severity")       val severity: Int = 3
)
