package ee.nano.data.local

import androidx.annotation.VisibleForTesting
import androidx.room3.ColumnTypeConverter
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.util.AppLog
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

class DiaryConverters {
    @ColumnTypeConverter fun timeSlotToString(v: TimeSlot): String = v.name
    @ColumnTypeConverter fun stringToTimeSlot(v: String): TimeSlot = TIME_SLOTS.read(v)

    @ColumnTypeConverter fun allergenCategoryToString(v: AllergenCategory): String = v.name
    @ColumnTypeConverter fun stringToAllergenCategory(v: String): AllergenCategory = ALLERGEN_CATEGORIES.read(v)

    @ColumnTypeConverter fun medicationCategoryToString(v: MedicationCategory): String = v.name
    @ColumnTypeConverter fun stringToMedicationCategory(v: String): MedicationCategory = MEDICATION_CATEGORIES.read(v)

    @ColumnTypeConverter fun medicationStatusToString(v: MedicationStatus): String = v.name
    @ColumnTypeConverter fun stringToMedicationStatus(v: String): MedicationStatus = MEDICATION_STATUSES.read(v)

    @ColumnTypeConverter fun reminderTypeToString(v: ReminderType): String = v.name
    @ColumnTypeConverter fun stringToReminderType(v: String): ReminderType = REMINDER_TYPES.read(v)

    @OptIn(ExperimentalAtomicApi::class)
    internal companion object {
        private const val TAG = "DiaryConverters"

        private const val MAX_LOGGED = 100
        private const val MAX_LOGGED_VALUE = 40

        private val TIME_SLOTS = EnumLookup("TimeSlot", TimeSlot.entries, TimeSlot.FULL_DAY)
        private val ALLERGEN_CATEGORIES = EnumLookup("AllergenCategory", AllergenCategory.entries, AllergenCategory.OTHER)
        private val MEDICATION_CATEGORIES = EnumLookup("MedicationCategory", MedicationCategory.entries, MedicationCategory.OTHER)
        private val MEDICATION_STATUSES = EnumLookup("MedicationStatus", MedicationStatus.entries, MedicationStatus.ACTIVE)
        private val REMINDER_TYPES = EnumLookup("ReminderType", ReminderType.entries, ReminderType.DAYS)

        private val loggedUnknown = AtomicReference<Set<String>>(emptySet())

        private fun AtomicReference<Set<String>>.add(value: String): Boolean {
            while (true) {
                val current = load()
                if (value in current) return false
                if (compareAndSet(current, current + value)) return true
            }
        }

        fun logUnknown(enumName: String, value: String, default: Enum<*>) {
            if (loggedUnknown.load().size >= MAX_LOGGED) return
            val shown = value.take(MAX_LOGGED_VALUE)
            if (loggedUnknown.add("$enumName:$shown")) {
                AppLog.w(TAG, "Unknown $enumName \"$shown\" in the diary database; read as ${default.name}")
            }
        }

        @VisibleForTesting
        fun resetLoggedForTests() = loggedUnknown.store(emptySet())
    }
}

private class EnumLookup<E : Enum<E>>(private val enumName: String, entries: List<E>, private val default: E) {
    private val byName: Map<String, E> = entries.associateBy { it.name }

    fun read(name: String): E = byName[name] ?: default.also { DiaryConverters.logUnknown(enumName, name, it) }
}
