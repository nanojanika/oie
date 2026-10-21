package ee.nano.data.local

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.testsupport.AppLogRecorder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DiaryConvertersTest {

    private val log = AppLogRecorder()

    private val converters = DiaryConverters()

    @BeforeTest
    fun setUp() {
        DiaryConverters.resetLoggedForTests()
        log.start()
    }

    @AfterTest
    fun tearDown() = log.stop()

    @Test
    fun `known names read as their constants`() {
        TimeSlot.entries.forEach { assertEquals(it, converters.stringToTimeSlot(converters.timeSlotToString(it))) }
        AllergenCategory.entries.forEach { assertEquals(it, converters.stringToAllergenCategory(it.name)) }
        MedicationCategory.entries.forEach { assertEquals(it, converters.stringToMedicationCategory(it.name)) }
        MedicationStatus.entries.forEach { assertEquals(it, converters.stringToMedicationStatus(it.name)) }
        ReminderType.entries.forEach { assertEquals(it, converters.stringToReminderType(it.name)) }
        assertEquals(0, log.count(TAG) { true })
    }

    @Test
    fun `unknown names read as each enum's documented default`() {
        assertEquals(TimeSlot.FULL_DAY, converters.stringToTimeSlot("NOON"))
        assertEquals(AllergenCategory.OTHER, converters.stringToAllergenCategory("POLLEN"))
        assertEquals(MedicationCategory.OTHER, converters.stringToMedicationCategory("TABLET"))
        assertEquals(MedicationStatus.ACTIVE, converters.stringToMedicationStatus("PAUSED"))
        assertEquals(ReminderType.DAYS, converters.stringToReminderType("YEARLY"))
    }

    @Test
    fun `an unknown value is logged once - and another value or enum once more`() {
        repeat(3) { converters.stringToMedicationStatus("PAUSED") }
        converters.stringToMedicationStatus("STOPPED")
        converters.stringToAllergenCategory("PAUSED")

        assertEquals(1, log.count(TAG) { "MedicationStatus \"PAUSED\"" in it })
        assertEquals(1, log.count(TAG) { "MedicationStatus \"STOPPED\"" in it })
        assertEquals(1, log.count(TAG) { "AllergenCategory \"PAUSED\"" in it })
        assertEquals(3, log.count(TAG) { true })
    }

    @Test
    fun `a long unknown value is logged cut short - and logging stops after a hundred values`() {
        converters.stringToTimeSlot("X".repeat(500))
        repeat(150) { converters.stringToTimeSlot("SLOT_$it") }

        assertEquals(1, log.count(TAG) { "\"${"X".repeat(40)}\"" in it })
        assertEquals(100, log.count(TAG) { true })
        assertEquals(TimeSlot.FULL_DAY, converters.stringToTimeSlot("SLOT_149"))
    }

    private companion object {
        const val TAG = "DiaryConverters"
    }
}
