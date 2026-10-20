package ee.nano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MedicationMergeTest {

    private fun record(id: Long, name: String) = MedicationRecord(id = id, name = name, isCustom = true, createdAt = 0)
    private fun entry(id: Long, medicationId: Long, start: String = "2026-06-01", remoteId: Long? = null) =
        MedicationEntry(id = id, medicationId = medicationId, startDate = start, remoteId = remoteId, createdAt = 0)

    @Test
    fun `two devices' same-named records merge into the local one and keep both courses`() {
        val local = MedicationLayer(listOf(entry(1, 100)), listOf(record(100, "Nasonex")))
        val remote = MedicationLayer(listOf(entry(2, 200, start = "2026-06-10")), listOf(record(200, "Nasonex")))

        val merged = mergeMedicationLayers(local, remote)

        assertEquals(listOf(100L), merged.records.map { it.id })
        assertEquals(listOf(1L to 100L, 2L to 100L), merged.entries.map { it.id to it.medicationId })
    }

    @Test
    fun `a record known by id is the same record and a new name is added`() {
        val local = MedicationLayer(emptyList(), listOf(record(100, "Nasonex")))
        val remote = MedicationLayer(
            listOf(entry(2, 100), entry(3, 300)),
            listOf(record(100, "Nasonex (renamed elsewhere)"), record(300, "Zyrtec"))
        )

        val merged = mergeMedicationLayers(local, remote)

        assertEquals(listOf("Nasonex", "Zyrtec"), merged.records.map { it.name })
        assertEquals(listOf(100L, 300L), merged.entries.map { it.medicationId })
    }

    @Test
    fun `a course already here by id or as an adopted copy is not added twice`() {
        val local = MedicationLayer(
            listOf(entry(1, 100), entry(7, 100, remoteId = 900)),
            listOf(record(100, "Nasonex"))
        )
        val remote = MedicationLayer(listOf(entry(1, 100), entry(900, 100), entry(901, 100)), emptyList())

        val merged = mergeMedicationLayers(local, remote)

        assertEquals(listOf(1L, 7L, 901L), merged.entries.map { it.id })
    }

    @Test
    fun `each synced layer maps against everything merged before it`() {
        val local = MedicationLayer(emptyList(), listOf(record(100, "Nasonex")))
        val ownRemote = MedicationLayer(listOf(entry(2, 300)), listOf(record(300, "Zyrtec")))
        val child = MedicationLayer(
            listOf(entry(3, 400), entry(4, 500), entry(5, 600)),
            listOf(record(400, "Zyrtec"), record(500, "Nasonex"), record(600, "Aerius"))
        )

        val merged = mergeMedicationLayers(local, ownRemote, child)

        assertEquals(listOf(100L, 300L, 600L), merged.records.map { it.id })
        assertEquals(listOf(2L to 300L, 3L to 300L, 4L to 100L, 5L to 600L), merged.entries.map { it.id to it.medicationId })
    }

    @Test
    fun `the id map of one layer does not leak into the next`() {
        val local = MedicationLayer(emptyList(), listOf(record(100, "Nasonex")))
        val first = MedicationLayer(listOf(entry(2, 200)), listOf(record(200, "Nasonex")))
        val second = MedicationLayer(listOf(entry(3, 200)), listOf(record(200, "Aerius")))

        val merged = mergeMedicationLayers(local, first, second)

        assertEquals(listOf("Nasonex", "Aerius"), merged.records.map { it.name })
        assertEquals(listOf(2L to 100L, 3L to 200L), merged.entries.map { it.id to it.medicationId })
    }

    @Test
    fun `without synced layers the local layer is returned unchanged`() {
        val local = MedicationLayer(listOf(entry(1, 100)), listOf(record(100, "Nasonex"), record(101, "Nasonex")))
        assertEquals(local, mergeMedicationLayers(local))
    }
}
