package ee.nano.data.local

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.testDatabaseBuilder
import ee.nano.testsupport.testDatabasePath
import ee.nano.testsupport.testDriver
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DiaryDaoAllergenFilterTest : PlatformDatabaseTest() {

    private lateinit var db: DiaryDatabase
    private lateinit var dao: DiaryDao

    @BeforeTest
    fun setUp() {
        testDatabasePath(DB_NAME)
        db = testDatabaseBuilder(DB_NAME)
            .setDriver(testDriver())
            .build()
        dao = db.diaryDao()
    }

    private suspend fun seed() {
        allergen(entry("2026-06-10", targetUid = null), "Kass")
        allergen(entry("2026-06-11", targetUid = "child"), "Koer")
        allergen(entry("2026-06-11", targetUid = "dependent"), "Tolm")
        allergen(entry("2026-06-20", targetUid = null), "Hallitus")
    }

    @AfterTest
    fun tearDown() = db.close()

    @Test
    fun `the owner sees only their own allergens`() = runTest {
        seed()
        assertEquals(listOf("Kass"), names(null))
    }

    @Test
    fun `a linked person sees only theirs`() = runTest {
        seed()
        assertEquals(listOf("Koer"), names("child"))
        assertEquals(listOf("Tolm"), names("dependent"))
    }

    @Test
    fun `an unknown person sees nothing`() = runTest {
        seed()
        assertEquals(emptyList<String>(), names("stranger"))
    }

    @Test
    fun `both range ends are inclusive and a day outside is left out`() = runTest {
        seed()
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

    private companion object {
        const val DB_NAME = "pollen_diary_dao.db"
    }
}
