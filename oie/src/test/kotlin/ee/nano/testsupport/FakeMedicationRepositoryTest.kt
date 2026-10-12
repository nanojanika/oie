package ee.nano.testsupport

import android.database.sqlite.SQLiteException
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [RobolectricSdk.TARGET])
class FakeMedicationRepositoryTest {

    private val custom = MedicationRecord(id = 7_000_001, name = "Vanema rohi", isCustom = true, createdAt = 1_000L)
    private val remote = MedicationEntry(id = 900, medicationId = 7_000_001, startDate = "2026-06-15", createdAt = 1_000L)

    @Test
    fun `a course insert that aborts mid-adoption rolls back the adopted record and its id`() = runBlocking {
        val fake = FakeMedicationRepository(records = listOf(MedicationRecord(name = "Zyrtec", createdAt = 1_000L)))
        fake.nextCourseInsertFailure = SQLiteException("disk I/O error")

        assertThrows(SQLiteException::class.java) { runBlocking { fake.adoptMedicationEntry(remote, custom, "child") } }

        assertNull(fake.getMedicationRecord(custom.id))
        assertEquals(listOf("Zyrtec"), fake.records.map { it.name })
        assertEquals(emptyList<MedicationEntry>(), fake.entries)
        assertEquals(2L, fake.insertMedicationWithFreshId(MedicationRecord(name = "Aerius", createdAt = 1_000L)).id)
        val adopted = fake.adoptMedicationEntry(remote, custom, "child")!!
        assertEquals(custom.copy(targetUid = "child"), fake.getMedicationRecord(custom.id))
        assertEquals(listOf(adopted.entry), fake.entries)
    }

    @Test
    fun `seed rows with id 0 each take the next id, as inserted one by one`() {
        val fake = FakeMedicationRepository(
            records = listOf(MedicationRecord(name = "Zyrtec", createdAt = 1_000L), MedicationRecord(name = "Aerius", createdAt = 1_000L)),
        )

        assertEquals(listOf(1L to "Zyrtec", 2L to "Aerius"), fake.records.map { it.id to it.name })
    }
}
