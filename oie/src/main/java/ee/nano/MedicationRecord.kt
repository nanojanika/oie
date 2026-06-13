package ee.nano

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MedicationCategory(val labelEt: String, val labelEn: String, val icon: String) {
    ANTIHISTAMINE("Antihistamiin",  "Antihistamine",  "💊"),
    NASAL_SPRAY("Ninasprei",        "Nasal spray",    "👃"),
    EYE_DROPS("Silmatilgad",        "Eye drops",      "👁"),
    CORTICOSTEROID("Kortikosteroid","Corticosteroid", "💉"),
    DECONGESTANT("Dekongestant",    "Decongestant",   "🫁"),
    IMMUNOTHERAPY("Immunoteraapia", "Immunotherapy",  "🧬"),
    OTHER("Muu",                    "Other",          "💊");

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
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
