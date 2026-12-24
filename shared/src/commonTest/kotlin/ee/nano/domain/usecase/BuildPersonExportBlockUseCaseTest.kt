package ee.nano.domain.usecase

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.quickMarkLabelsByDate
import ee.nano.domain.model.statusOn
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.util.AppLanguage
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenFact
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.courseKey
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.util.AppStrings
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BuildPersonExportBlockUseCaseTest {

    private val sneeze = SymptomRecord(id = 1L, nameEt = "Aevastamine", icon = "🤧")
    private val catalog = FakeSymptomCatalogRepository(listOf(sneeze))
    private val dayMarks = FakeDayMarkRepository()
    private val diaryEntries = FakeDiaryEntryRepository(dayMarks = dayMarks, catalog = catalog)
    private val cleanups = FakePendingCleanupRepository()
    private val profile = FakeUserProfileRepository().apply { save(get().copy(nickname = "Ann", avatar = "🦊")) }
    private val personCache = FakePersonCacheRepository(profile)
    private val sync = FakeSyncRoles()

    private suspend fun block(
        key: String,
        medications: FakeMedicationRepository = FakeMedicationRepository(),
        pending: IPendingCleanupRepository = cleanups,
    ) = useCase(medications, pending)(key, START, END, emptySet(), AppLanguage.ET)

    private fun useCase(
        medications: FakeMedicationRepository = FakeMedicationRepository(),
        pending: IPendingCleanupRepository = cleanups,
    ) = BuildPersonExportBlockUseCase(
        PersonRecordsReader(diaryEntries, dayMarks, medications, pending, sync, sync),
        catalog, profile, personCache, sync, sync, TestClock("2026-05-15T09:00:00Z")
    )

    private fun detail(id: Long, date: String, notes: String = "") =
        DiaryEntryWithDetails(DiaryEntry(id = id, date = date, notes = notes), listOf(DiarySymptom(id, 1L, 3)), emptyList())

    @Test
    fun `self merges room with the own mirror and is named by the profile`() = runTest {
        dayMarks.insertSymptomMark(SymptomMark(id = 1L, date = "2026-05-02"))
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-03"))
        diaryEntries.insertDiarySymptom(DiarySymptom(5L, 1L, 4))
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 2L, date = "2026-05-04"), SymptomMark(id = 3L, date = "2026-06-30"))
        sync.remoteOwnQuickMarks.value = listOf(QuickMark(id = 9L, date = "2026-05-05", icon = "🌧"))

        val self = block("self")

        assertEquals("🦊 Ann", self.displayName)
        assertEquals(setOf("2026-05-03"), self.symptomDates)
        assertEquals(setOf("2026-05-02", "2026-05-04"), self.markedDayDates)
        assertEquals(mapOf("2026-05-03" to 4), self.symptomSeverityByDate)
        assertEquals(mapOf("2026-05-03" to listOf("🤧 Aevastamine")), self.symptomsByDate)
        assertEquals(setOf("2026-05-05"), self.quickMarksByDate.keys)
    }

    @Test
    fun `a linked child is read from the synced copy and named from the person cache`() = runTest {
        personCache.savePersonName("child", "Mia")
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(SymptomMark(id = 1L, date = "2026-05-02")))
        sync.childrenDiaryDetails.value = mapOf("child" to listOf(detail(5L, "2026-05-03")))

        val child = block("child:child")

        assertEquals("Mia", child.displayName)
        assertEquals(setOf("2026-05-03"), child.symptomDates)
        assertEquals(setOf("2026-05-02"), child.markedDayDates)
        assertEquals(mapOf("2026-05-03" to 3), child.symptomSeverityByDate)
    }

    @Test
    fun `a linked child's allergens - quick marks and taken logs come from the synced copy - kept to the period`() = runTest {
        personCache.savePersonName("child", "Mia")
        val pollen = AllergenEntry(diaryEntryId = 5L, name = "Kask", category = AllergenCategory.entries.first(), severity = 4)
        val withAllergen = DiaryEntryWithDetails(DiaryEntry(id = 5L, date = "2026-05-03", stationId = 8), listOf(DiarySymptom(5L, 1L, 3)), listOf(pollen))
        val lateEntry = DiaryEntryWithDetails(DiaryEntry(id = 6L, date = "2026-06-02"), listOf(DiarySymptom(6L, 1L, 5)), listOf(pollen.copy(diaryEntryId = 6L)))
        val quick = QuickMark(id = 7L, date = "2026-05-04", icon = "🌧", stationId = 3)
        val drops = MedicationRecord(id = 3L, name = "Tilgad")
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-04-20", endDate = "2026-05-10")
        sync.childrenDiaryDetails.value = mapOf("child" to listOf(withAllergen, lateEntry))
        sync.childrenQuickMarks.value = mapOf("child" to listOf(quick, QuickMark(id = 8L, date = "2026-04-30", icon = "☀")))
        sync.childrenMedicationEntries.value = mapOf("child" to listOf(course))
        sync.childrenMedicationRecords.value = mapOf("child" to listOf(drops))
        sync.childrenMedicationTakenLogs.value = mapOf(
            "child" to listOf(
                MedicationTakenLog(id = 1L, medicationEntryId = 9L, date = "2026-05-02", takenByUid = "child"),
                MedicationTakenLog(id = 2L, medicationEntryId = 9L, date = "2026-04-25", takenByUid = "child")
            )
        )

        val child = block("child:child")

        assertEquals(
            PersonExportBlock(
                displayName = "Mia",
                symptomDates = setOf("2026-05-03"),
                symptomSeverityByDate = mapOf("2026-05-03" to 3),
                symptomsByDate = mapOf("2026-05-03" to listOf("🤧 Aevastamine")),
                allergensByDate = mapOf("2026-05-03" to listOf(AllergenEvent("Kask", 4))),
                quickMarksByDate = quickMarkLabelsByDate(listOf(quick), AppLanguage.ET),
                medicationPeriods = listOf(
                    MedicationPeriodDisplay(
                        medicationName = "Tilgad", category = drops.category, startDate = "2026-04-20", endDate = "2026-05-10",
                        status = course.statusOn("2026-05-15"), isCustom = false, courseId = course.courseKey
                    )
                ),
                medicationTakenLogs = listOf(MedicationTakenFact("2026-05-02", "Tilgad", "child", false)),
                stationIdsByDate = mapOf("2026-05-03" to setOf(8), "2026-05-04" to setOf(3))
            ),
            child
        )
    }

    @Test
    fun `a listed child or managed person is named with the avatar the sheet shows as the own profile is`() = runTest {
        sync.linkedChildren.value = listOf(LinkedChild(uid = "child", nickname = "Kaja", avatar = "🐱", colorIndex = 0))
        sync.dependents.value = listOf(DependentPerson(id = "dep", nickname = "Vanaema", avatar = "🐻", colorIndex = 0))

        assertEquals("🐱 Kaja", block("child:child").displayName)
        assertEquals("🐻 Vanaema", block("dependent:dep").displayName)
        assertEquals(listOf("🦊 Ann", "🐱 Kaja"), useCase().displayNames(listOf("self", "child:child"), AppLanguage.ET))
    }

    @Test
    fun `a dependent merges room rows of its id with its mirror`() = runTest {
        personCache.savePersonName("dep", "Isa")
        dayMarks.insertSymptomMark(SymptomMark(id = 1L, date = "2026-05-02", targetUid = "dep"))
        sync.dependentSymptomMarks.value = mapOf("dep" to listOf(SymptomMark(id = 2L, date = "2026-05-06", targetUid = "dep")))

        val dependent = block("dependent:dep")

        assertEquals("Isa", dependent.displayName)
        assertEquals(setOf("2026-05-02", "2026-05-06"), dependent.markedDayDates)
    }

    @Test
    fun `a person neither listed nor cached is named by its kind's label - and an unknown key gives an empty block`() = runTest {
        assertEquals(AppStrings.get("setup.role.child", AppLanguage.ET), block("child:child-uid").displayName)
        assertEquals(AppStrings.get("context.person", AppLanguage.ET), block("dependent:dep-id").displayName)
        assertEquals(PersonExportBlock(displayName = "mystery"), block("mystery"))
    }

    @Test
    fun `names two or more people share are numbered in order - a unique one stays - a real numbered name is not doubled`() {
        val child = AppStrings.get("setup.role.child", AppLanguage.ET)
        val person = AppStrings.get("context.person", AppLanguage.ET)
        assertEquals(
            listOf("$child 1", "$person", "$child 2"),
            useCase().displayNames(listOf("child:a", "dependent:d", "child:b"), AppLanguage.ET)
        )
        assertEquals(listOf("Laps 2", "Laps 1", "Laps 3"), numberRepeatedNames(listOf("Laps", "Laps 1", "Laps")))
        assertEquals(listOf("Mia", "Isa"), numberRepeatedNames(listOf("Mia", "Isa")))
    }

    @Test
    fun `a mirror entry still being rewritten by a pending cleanup is left out - the room copy stays`() = runTest {
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-03", notes = "merged"))
        diaryEntries.insertDiarySymptom(DiarySymptom(5L, 1L, 2))
        cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L))
        sync.remoteOwnDiaryDetails.value = listOf(detail(77L, "2026-05-04", "loser"), detail(5L, "2026-05-03", "stale"), detail(8L, "2026-05-07"))

        val self = block("self")

        assertEquals(setOf("2026-05-03", "2026-05-07"), self.symptomSeverityByDate.keys, "the loser is gone and the unrelated entry stays")
        assertEquals(2, self.symptomSeverityByDate["2026-05-03"], "the survivor is Room's copy (feeling 2), not the stale mirror's (3)")
    }

    @Test
    fun `a dependent's pending cleanups filter its own mirror - not the owner's`() = runTest {
        cleanups.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 78L, targetUid = "dep"))
        sync.dependentDiaryDetails.value = mapOf("dep" to listOf(detail(77L, "2026-05-04"), detail(8L, "2026-05-07")))
        sync.remoteOwnDiaryDetails.value = listOf(detail(77L, "2026-05-05"))

        assertEquals(setOf("2026-05-07"), block("dependent:dep").symptomSeverityByDate.keys)
        assertEquals(setOf("2026-05-05"), block("self").symptomSeverityByDate.keys, "the owner's mirror is not filtered by the dependent's cleanup")
    }

    @Test
    fun `unreadable pending cleanups leave the mirror unfiltered`() = runTest {
        sync.remoteOwnDiaryDetails.value = listOf(detail(77L, "2026-05-04"))
        val unreadable = object : IPendingCleanupRepository by cleanups {
            override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> = throw IllegalStateException("db closed")
        }

        assertEquals(setOf("2026-05-04"), block("self", pending = unreadable).symptomSeverityByDate.keys)
    }

    @Test
    fun `a blank cached name falls back to the kind's label and a blank nickname to the default label`() = runTest {
        personCache.savePersonName("child", "  ")
        profile.save(profile.get().copy(nickname = ""))

        assertEquals(AppStrings.get("setup.role.child", AppLanguage.ET), block("child:child").displayName)
        assertEquals("🦊 ${AppStrings.get("pollen.mine", AppLanguage.ET)}", block("self").displayName)
    }

    @Test
    fun `the medication columns hold the courses overlapping the range and the taken facts dated in it`() = runTest {
        val drops = MedicationRecord(id = 3L, name = "Tilgad")
        val inRange = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-04-20", endDate = "2026-05-02", remoteId = 900L)
        val outside = MedicationEntry(id = 10L, medicationId = 3L, startDate = "2026-06-01")
        val medications = FakeMedicationRepository(
            records = listOf(drops),
            entries = listOf(inRange, outside),
            takenLogs = listOf(
                MedicationTakenLog(id = 1L, medicationEntryId = 9L, date = "2026-05-01"),
                MedicationTakenLog(id = 2L, medicationEntryId = 9L, date = "2026-04-30"),
            )
        )
        sync.remoteOwnMedicationTakenLogs.value = listOf(MedicationTakenLog(id = 3L, medicationEntryId = 900L, date = "2026-05-02", takenByUid = "parent"))

        val self = block("self", medications = medications)

        assertEquals(listOf("2026-04-20"), self.medicationPeriods.map { it.startDate })
        assertEquals(
            listOf(MedicationTakenFact("2026-05-01", "Tilgad", null, false), MedicationTakenFact("2026-05-02", "Tilgad", "parent", false)),
            self.medicationTakenLogs.sortedBy { it.date }
        )
    }

    @Test
    fun `a room entry's custom symptom keeps its own name - not the unknown-symptom label`() = runTest {
        catalog.insertSymptom(SymptomRecord(id = 42L, nameEt = "Silmade sügelus", icon = "👁", isCustom = true))
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-03"))
        diaryEntries.insertDiarySymptom(DiarySymptom(5L, 42L, 2))

        assertEquals(mapOf("2026-05-03" to listOf("👁 Silmade sügelus")), block("self").symptomsByDate)
    }

    private companion object {
        const val START = "2026-05-01"
        const val END = "2026-05-31"
    }
}
