package ee.nano

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MedicationCategory(val labelEt: String, val icon: String) {
    ANTIHISTAMINE("Antihistamiin", "💊"),
    NASAL_SPRAY("Ninasprei", "👃"),
    EYE_DROPS("Silmatilgad", "👁"),
    CORTICOSTEROID("Kortikosteroid", "💉"),
    DECONGESTANT("Dekongestant", "🫁"),
    IMMUNOTHERAPY("Immunoteraapia", "🧬"),
    OTHER("Muu", "💊")
}

@Entity(tableName = "medication_records")
data class MedicationRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "name")       val name: String,
    @ColumnInfo(name = "dosage")     val dosage: String = "",
    @ColumnInfo(name = "category")   val category: MedicationCategory = MedicationCategory.ANTIHISTAMINE,
    @ColumnInfo(name = "icon")       val icon: String = "",
    @ColumnInfo(name = "is_custom")  val isCustom: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)
