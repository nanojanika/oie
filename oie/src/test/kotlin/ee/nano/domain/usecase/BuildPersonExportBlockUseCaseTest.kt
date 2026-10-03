package ee.nano.domain.usecase

import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.util.AppLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BuildPersonExportBlockUseCaseTest {

    private val sneeze = SymptomRecord(id = 1L, nameEt = "Aevastamine", icon = "🤧")
    private val dayMarks = FakeDayMarkRepository()
    private val diaryEntries = FakeDiaryEntryRepository(dayMarks = dayMarks)
    private val cleanups = FakePendingCleanupRepository()
    private val profile = FakeUserProfileRepository().apply { save(get().copy(nickname = "Ann", avatar = "🦊")) }
    private val personCache = FakePersonCacheRepository(profile)
    private val sync = FakeSyncRoles()

    private fun block(key: String) = runBlocking {
        BuildPersonExportBlockUseCase(
            diaryEntries, FakeSymptomCatalogRepository(listOf(sneeze)), dayMarks, FakeMedicationRepository(), cleanups,
            profile, personCache, sync, sync, sync
        )(key, START, END, emptySet(), AppLanguage.ET)
    }

    private fun detail(id: Long, date: String, notes: String = "") =
        DiaryEntryWithDetails(DiaryEntry(id = id, date = date, notes = notes), listOf(DiarySymptom(id, 1L, 3)), emptyList())

    @Test
    fun `self merges room with the own mirror and is named by the profile`() {
        runBlocking {
            dayMarks.insertSymptomMark(SymptomMark(id = 1L, date = "2026-05-02"))
            diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-03"))
            diaryEntries.insertDiarySymptom(DiarySymptom(5L, 1L, 4))
        }
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 2L, date = "2026-05-04"), SymptomMark(id = 3L, date = "2026-06-30"))
        sync.remoteOwnQuickMarks.value = listOf(QuickMark(id = 9L, date = "2026-05-05", icon = "🌧"))

        val self = block("self")

        assertEquals("🦊 Ann", self.displayName)
        assertEquals(setOf("2026-05-02", "2026-05-04"), self.symptomMarkedDates)
        assertEquals(mapOf("2026-05-03" to 4), self.symptomSeverityByDate)
        assertEquals(mapOf("2026-05-03" to listOf("🤧 Aevastamine")), self.symptomsByDate)
        assertEquals(setOf("2026-05-05"), self.quickMarksByDate.keys)
    }

    @Test
    fun `a linked child is read from the synced copy and named from the person cache`() {
        personCache.savePersonName("child", "Mia")
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(SymptomMark(id = 1L, date = "2026-05-02")))
        sync.childrenDiaryDetails.value = mapOf("child" to listOf(detail(5L, "2026-05-03")))

        val child = block("child:child")

        assertEquals("Mia", child.displayName)
        assertEquals(setOf("2026-05-02"), child.symptomMarkedDates)
        assertEquals(mapOf("2026-05-03" to 3), child.symptomSeverityByDate)
    }

    @Test
    fun `a dependent merges room rows of its id with its mirror`() {
        personCache.savePersonName("dep", "Isa")
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 1L, date = "2026-05-02", targetUid = "dep")) }
        sync.dependentSymptomMarks.value = mapOf("dep" to listOf(SymptomMark(id = 2L, date = "2026-05-06", targetUid = "dep")))

        val dependent = block("dependent:dep")

        assertEquals("Isa", dependent.displayName)
        assertEquals(setOf("2026-05-02", "2026-05-06"), dependent.symptomMarkedDates)
    }

    @Test
    fun `a person without a cached name falls back to the uid, and an unknown key gives an empty block`() {
        assertEquals("child-uid", block("child:child-uid").displayName)
        assertEquals("dep-id", block("dependent:dep-id").displayName)
        assertEquals(PersonExportBlockUnderTest.empty("mystery"), block("mystery"))
    }

    @Test
    fun `a mirror entry still being rewritten by a pending cleanup is left out, the room copy stays`() {
        runBlocking {
            diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-03", notes = "merged"))
            cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L))
        }
        sync.remoteOwnDiaryDetails.value = listOf(detail(77L, "2026-05-04", "loser"), detail(5L, "2026-05-03", "stale"), detail(8L, "2026-05-07"))

        val self = block("self")

        assertEquals("the loser is gone, the survivor is Room's, the unrelated entry stays", setOf("2026-05-07"), self.symptomSeverityByDate.keys)
    }

    private object PersonExportBlockUnderTest {
        fun empty(name: String) = ee.nano.domain.model.PersonExportBlock(displayName = name)
    }

    private companion object {
        const val START = "2026-05-01"
        const val END = "2026-05-31"
    }
}
