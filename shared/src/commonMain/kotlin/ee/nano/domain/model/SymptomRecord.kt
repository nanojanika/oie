package ee.nano.domain.model



import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "symptom_records")
data class SymptomRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "name_et")
    val nameEt: String,

    @ColumnInfo(name = "icon")
    val icon: String,

    @ColumnInfo(name = "is_custom")
    val isCustom: Boolean = false
)
