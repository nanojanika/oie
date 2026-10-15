package ee.nano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncedSymptomCatalogueTest {

    private val local = listOf(
        SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧"),
        SymptomRecord(id = 17, nameEt = "Kõhuvalu", icon = "🤢", isCustom = true)
    )

    @Test
    fun `a symptom whose record is this phone's own row keeps its id, even when another local symptom shares its trimmed name`() {
        val twins = local + listOf(
            SymptomRecord(id = 42, nameEt = "Köha", icon = "😮‍💨", isCustom = true),
            SymptomRecord(id = 43, nameEt = "Köha ", icon = "🫁", isCustom = true)
        )
        val catalogue = SyncedSymptomCatalogue(twins, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val detail = detail("2026-06-01", symptoms = listOf(DiarySymptom(1, 43, 2)), records = listOf(twins.last()))

        val placed = catalogue.place(listOf(detail))

        assertEquals("43 is not merged into 42 by its trimmed name", listOf(43L), placed.symptoms.map { it.symptomId })
        assertEquals(twins, placed.records)
    }

    @Test
    fun `a synced symptom is matched by its record, not by its id`() {
        val catalogue = SyncedSymptomCatalogue(local, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val detail = detail(
            "2026-06-01",
            symptoms = listOf(DiarySymptom(1, 42, 4), DiarySymptom(1, 1, null)),
            records = listOf(
                SymptomRecord(id = 42, nameEt = "Kõhuvalu", icon = "🤢", isCustom = true),
                SymptomRecord(id = 1, nameEt = "Oma asi", icon = "🧪", isCustom = true)
            )
        )

        val symptoms = catalogue.symptomsOf(detail)

        assertEquals(listOf(17L to 4, -2L to null), symptoms.map { it.symptomId to it.severity })
        assertEquals(listOf(SymptomRecord(id = -2, nameEt = "Oma asi", icon = "🧪", isCustom = true)), catalogue.addedRecords)
        assertEquals(local + catalogue.addedRecords, catalogue.all)
    }

    @Test
    fun `the same name and kind wins over a same-named symptom of the other kind`() {
        val withTwin = local + SymptomRecord(id = 30, nameEt = "Aevastamine", icon = "🌀", isCustom = true)
        val catalogue = SyncedSymptomCatalogue(withTwin, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)

        assertEquals(30L, catalogue.idOf(SymptomRecord(id = 9, nameEt = "Aevastamine", icon = "", isCustom = true), 9))
        assertEquals(1L, catalogue.idOf(SymptomRecord(id = 9, nameEt = "Aevastamine", icon = "", isCustom = false), 9))
        assertEquals(17L, catalogue.idOf(SymptomRecord(id = 9, nameEt = "Kõhuvalu", icon = "", isCustom = false), 9))
    }

    @Test
    fun `one unknown name gets one synthetic id, and a symptom without its record keeps its id`() {
        val catalogue = SyncedSymptomCatalogue(local, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val unknown = SymptomRecord(id = 5, nameEt = "Uus", icon = "✨", isCustom = true)

        val byDate = catalogue.symptomsByDate(
            listOf(
                detail("2026-06-01", listOf(DiarySymptom(1, 5, 2)), listOf(unknown)),
                detail("2026-06-02", listOf(DiarySymptom(2, 8, 3)), listOf(unknown.copy(id = 8))),
                detail("2026-06-02", listOf(DiarySymptom(3, 1, 5)), emptyList())
            )
        )

        assertEquals(
            mapOf("2026-06-01" to listOf(-2L), "2026-06-02" to listOf(-2L, 1L)),
            byDate.mapValues { (_, ds) -> ds.map { it.symptomId } }
        )
        assertEquals(1, catalogue.addedRecords.size)
    }

    @Test
    fun `names are compared trimmed and a blank name keeps a predefined synced id`() {
        val catalogue = SyncedSymptomCatalogue(local, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)

        assertEquals(1L, catalogue.idOf(SymptomRecord(id = 9, nameEt = " Aevastamine ", icon = ""), 9))
        assertEquals(1L, catalogue.idOf(SymptomRecord(id = 1, nameEt = "  ", icon = ""), 1))
        assertEquals(emptyList<SymptomRecord>(), catalogue.addedRecords)
    }

    @Test
    fun `a record-less id of one of this phone's custom symptoms is not taken for it`() {
        val catalogue = SyncedSymptomCatalogue(local, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)

        assertEquals(-2L, catalogue.idOf(null, 17))
        assertEquals(listOf(SyncedSymptomCatalogue.UNKNOWN_SYMPTOM_NAME_ET), catalogue.addedRecords.map { it.nameEt })
    }

    @Test
    fun `a synced symptom without a record and an unknown id gets the unknown-symptom entry`() {
        val catalogue = SyncedSymptomCatalogue(local, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val unknown = SymptomRecord(id = -2, nameEt = SyncedSymptomCatalogue.UNKNOWN_SYMPTOM_NAME_ET, icon = "❔", isCustom = true)

        val byDate = catalogue.symptomsByDate(
            listOf(
                detail("2026-06-01", listOf(DiarySymptom(1, 42, 3), DiarySymptom(1, 1, 2), DiarySymptom(1, 43, 5)), emptyList()),
                detail("2026-06-02", listOf(DiarySymptom(2, 43, null)), emptyList())
            )
        )
        val blank = catalogue.idOf(SymptomRecord(id = 44, nameEt = " ", icon = ""), 44)

        assertEquals(
            mapOf("2026-06-01" to listOf(-2L, 1L, -2L), "2026-06-02" to listOf(-2L)),
            byDate.mapValues { (_, ds) -> ds.map { it.symptomId } }
        )
        assertEquals(-2L, blank)
        assertEquals(listOf(unknown), catalogue.addedRecords)
        assertEquals("Tundmatu sümptom", catalogue.addedRecords.single().nameEt)
    }

    @Test
    fun `the unknown-symptom entry reuses a local symptom of that name and waits for the local list`() {
        val withSaved = local + SymptomRecord(id = 50, nameEt = "Tundmatu sümptom", icon = "❔", isCustom = true)
        assertEquals(50L, SyncedSymptomCatalogue(withSaved, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID).idOf(null, 42))

        val notLoaded = SyncedSymptomCatalogue(emptyList(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        assertEquals(42L, notLoaded.idOf(null, 42))
        assertEquals(emptyList<SymptomRecord>(), notLoaded.addedRecords)
    }

    @Test
    fun `a synthetic id skips an id the catalogue already uses`() {
        val catalogue = SyncedSymptomCatalogue(
            local + SymptomRecord(id = -2, nameEt = "Taken", icon = ""),
            SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID
        )

        assertEquals(-3L, catalogue.idOf(SymptomRecord(id = 5, nameEt = "Uus", icon = ""), 5))
    }

    private fun detail(date: String, symptoms: List<DiarySymptom>, records: List<SymptomRecord>) =
        DiaryEntryWithDetails(DiaryEntry(id = symptoms.first().diaryEntryId, date = date), symptoms, emptyList(), records)
}
