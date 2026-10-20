package ee.nano.data.local

import android.app.Application
import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DiaryConvertersTest {

    @get:Rule
    val log = AppLogRule()

    private val converters = DiaryConverters()

    @Before
    fun setUp() = DiaryConverters.resetLoggedForTests()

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
    fun `an unknown value is logged once, and another value or enum once more`() {
        repeat(3) { converters.stringToMedicationStatus("PAUSED") }
        converters.stringToMedicationStatus("STOPPED")
        converters.stringToAllergenCategory("PAUSED")

        assertEquals(1, log.count(TAG) { "MedicationStatus \"PAUSED\"" in it })
        assertEquals(1, log.count(TAG) { "MedicationStatus \"STOPPED\"" in it })
        assertEquals(1, log.count(TAG) { "AllergenCategory \"PAUSED\"" in it })
        assertEquals(3, log.count(TAG) { true })
    }

    @Test
    fun `a long unknown value is logged cut short, and logging stops after a hundred values`() {
        converters.stringToTimeSlot("X".repeat(500))
        repeat(150) { converters.stringToTimeSlot("SLOT_$it") }

        assertEquals(1, log.count(TAG) { "\"${"X".repeat(40)}\"" in it })
        assertEquals(100, log.count(TAG) { true })
        assertEquals(TimeSlot.FULL_DAY, converters.stringToTimeSlot("SLOT_149"))
    }

    @Test
    fun `a row with an unknown status reads as active instead of failing the query`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.diaryDao()
            dao.insertMedication(MedicationRecord(id = 1, name = "Zyrtec", isCustom = true, createdAt = 0))
            dao.insertMedicationEntry(
                MedicationEntry(id = 1, medicationId = 1, startDate = "2026-06-01", status = MedicationStatus.PLANNED, createdAt = 0)
            )
            db.useWriterConnection { it.usePrepared("UPDATE medication_entries SET status = 'PAUSED'") { s -> s.step() } }

            assertEquals(listOf(MedicationStatus.ACTIVE), dao.getAllMedicationEntriesOwn().map { it.status })
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TAG = "DiaryConverters"
    }
}
