package ee.nano.data.local

import androidx.room.TypeConverter
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot

class DiaryConverters {
    @TypeConverter fun timeSlotToString(v: TimeSlot): String = v.name
    @TypeConverter fun stringToTimeSlot(v: String): TimeSlot = TimeSlot.valueOf(v)

    @TypeConverter fun allergenCategoryToString(v: AllergenCategory): String = v.name
    @TypeConverter fun stringToAllergenCategory(v: String): AllergenCategory = AllergenCategory.valueOf(v)

    @TypeConverter fun medicationCategoryToString(v: MedicationCategory): String = v.name
    @TypeConverter fun stringToMedicationCategory(v: String): MedicationCategory = MedicationCategory.valueOf(v)

    @TypeConverter fun medicationStatusToString(v: MedicationStatus): String = v.name
    @TypeConverter fun stringToMedicationStatus(v: String): MedicationStatus = MedicationStatus.valueOf(v)

    @TypeConverter fun reminderTypeToString(v: ReminderType): String = v.name
    @TypeConverter fun stringToReminderType(v: String): ReminderType =
        ReminderType.entries.firstOrNull { it.name == v } ?: ReminderType.DAYS
}
