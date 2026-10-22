package ee.nano.data.local

import android.app.Application
import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.enum.MedicationStatus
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
class DiaryConvertersAndroidTest {

    @get:Rule
    val log = AppLogRule()

    @Before
    fun setUp() = DiaryConverters.resetLoggedForTests()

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
}
