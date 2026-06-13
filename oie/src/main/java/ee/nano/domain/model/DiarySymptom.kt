package ee.nano.domain.model

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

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
    @ColumnInfo(name = "severity")       val severity: Int = 3
)
