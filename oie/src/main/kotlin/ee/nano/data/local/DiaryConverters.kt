package ee.nano.data.local

import androidx.room3.ColumnTypeConverter
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot

class DiaryConverters {
    @ColumnTypeConverter fun timeSlotToString(v: TimeSlot): String = v.name
    @ColumnTypeConverter fun stringToTimeSlot(v: String): TimeSlot = TimeSlot.valueOf(v)

    @ColumnTypeConverter fun allergenCategoryToString(v: AllergenCategory): String = v.name
    @ColumnTypeConverter fun stringToAllergenCategory(v: String): AllergenCategory = AllergenCategory.valueOf(v)

    @ColumnTypeConverter fun medicationCategoryToString(v: MedicationCategory): String = v.name
    @ColumnTypeConverter fun stringToMedicationCategory(v: String): MedicationCategory = MedicationCategory.valueOf(v)

    @ColumnTypeConverter fun medicationStatusToString(v: MedicationStatus): String = v.name
    @ColumnTypeConverter fun stringToMedicationStatus(v: String): MedicationStatus = MedicationStatus.valueOf(v)

    @ColumnTypeConverter fun reminderTypeToString(v: ReminderType): String = v.name
    @ColumnTypeConverter fun stringToReminderType(v: String): ReminderType =
        ReminderType.entries.firstOrNull { it.name == v } ?: ReminderType.DAYS
}
