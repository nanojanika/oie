package ee.nano.data.local

import android.app.Application
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DiaryDaoAllergenFilterTest {

    private lateinit var db: DiaryDatabase
    private lateinit var dao: DiaryDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .allowMainThreadQueries()
            .build()
        dao = db.diaryDao()
        runBlocking {
            allergen(entry("2026-06-10", targetUid = null), "Kass")
            allergen(entry("2026-06-11", targetUid = "child"), "Koer")
            allergen(entry("2026-06-11", targetUid = "dependent"), "Tolm")
            allergen(entry("2026-06-20", targetUid = null), "Hallitus")
        }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `the owner sees only their own allergens`() = runBlocking {
        assertEquals(listOf("Kass"), names(null))
    }

    @Test
    fun `a linked person sees only theirs`() = runBlocking {
        assertEquals(listOf("Koer"), names("child"))
        assertEquals(listOf("Tolm"), names("dependent"))
    }

    @Test
    fun `an unknown person sees nothing`() = runBlocking {
        assertEquals(emptyList<String>(), names("stranger"))
    }

    @Test
    fun `both range ends are inclusive and a day outside is left out`() = runBlocking {
        assertEquals(setOf("Kass", "Hallitus"), dao.getAllergensInRange("2026-06-10", "2026-06-20", null).map { it.name }.toSet())
        assertEquals(emptyList<String>(), dao.getAllergensInRange("2026-06-12", "2026-06-19", null).map { it.name })
    }

    private suspend fun names(targetUid: String?) =
        dao.getAllergensInRange("2026-06-01", "2026-06-15", targetUid).map { it.name }

    private suspend fun entry(date: String, targetUid: String?): Long =
        dao.insertEntry(DiaryEntry(date = date, targetUid = targetUid))

    private suspend fun allergen(entryId: Long, name: String) {
        dao.insertAllergen(AllergenEntry(diaryEntryId = entryId, name = name, category = AllergenCategory.OTHER))
    }
}
