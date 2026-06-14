package ee.nano.domain.model

import ee.nano.domain.enum.AllergenCategory

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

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
