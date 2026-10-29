package ee.nano.ui.pollen

import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.selectedContextRepository
import kotlin.test.Test
import kotlin.test.assertEquals

class PollenSymptomLabelsTest {

    private val sneezing = SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")
    private val cough = SymptomRecord(id = 4, nameEt = "Köha", icon = "🗣")
    private val catalog = listOf(sneezing, cough)

    @Test
    fun `a linked child's synced symptoms are labelled like this phone's own`() {
        val labels = pollenSymptomLabels(
            local = listOf("2026-10-13" to DiarySymptom(diaryEntryId = 7, symptomId = 4)),
            synced = listOf(detail("2026-10-14", sneezing, cough), detail("2026-10-14", sneezing)),
            catalog = catalog
        ) { true }

        assertEquals(mapOf("2026-10-13" to listOf("🗣 Köha"), "2026-10-14" to listOf("🤧 Aevastamine", "🗣 Köha")), labels)
    }

    @Test
    fun `a child's custom symptom unknown here is named from its synced record, and only monitored ones show`() {
        val itch = SymptomRecord(id = 42, nameEt = "Kõrvasügelus", icon = "👂", isCustom = true)
        val all = pollenSymptomLabels(emptyList(), listOf(detail("2026-10-09", itch)), catalog) { true }
        assertEquals(mapOf("2026-10-09" to listOf("👂 Kõrvasügelus")), all)

        val onlySneezing = pollenSymptomLabels(emptyList(), listOf(detail("2026-10-09", itch, sneezing)), catalog) { it == sneezing.id }
        assertEquals(mapOf("2026-10-09" to listOf("🤧 Aevastamine")), onlySneezing)
    }

    @Test
    fun `the feed carries the selected linked child's synced diary, and no one else's`() {
        val sync = FakeSyncRoles()
        val context = selectedContextRepository()
        val feed = PollenSyncedFeed(context, sync, sync, sync)
        val kidsDiary = listOf(detail("2026-10-14", sneezing))
        sync.childrenDiaryDetails.value = mapOf("kid" to kidsDiary, "other" to listOf(detail("2026-10-01", cough)))

        assertEquals(emptyList(), feed.snapshot().diaryDetails, "the own diary is in Room")
        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid")) }
        assertEquals(kidsDiary, feed.snapshot().diaryDetails)
    }

    private fun detail(date: String, vararg symptoms: SymptomRecord) = DiaryEntryWithDetails(
        entry = DiaryEntry(id = 1, date = date),
        symptoms = symptoms.map { DiarySymptom(diaryEntryId = 1, symptomId = it.id) },
        allergens = emptyList(),
        symptomRecords = symptoms.toList()
    )
}
