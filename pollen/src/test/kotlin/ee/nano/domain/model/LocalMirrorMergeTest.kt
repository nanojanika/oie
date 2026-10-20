package ee.nano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalMirrorMergeTest {

    private data class Row(val id: Long, val value: String, val updatedAt: Long? = null)

    private fun merge(local: List<Row>, mirror: List<Row>, stamped: Boolean = false) =
        if (stamped) mergeLocalAndMirror(local, mirror, id = { it.id }, updatedAt = { it.updatedAt })
        else mergeLocalAndMirror(local, mirror, id = { it.id })

    @Test
    fun `on a shared id without timestamps the mirror copy wins`() {
        val merged = merge(listOf(Row(1, "room")), listOf(Row(1, "mirror")))
        assertEquals(listOf(Row(1, "mirror")), merged)
    }

    @Test
    fun `records on one side only are all kept, local order first then mirror-only in mirror order`() {
        val merged = merge(
            local = listOf(Row(3, "room3"), Row(1, "room1"), Row(2, "room2")),
            mirror = listOf(Row(5, "m5"), Row(1, "m1"), Row(4, "m4"))
        )
        assertEquals(listOf(Row(3, "room3"), Row(1, "m1"), Row(2, "room2"), Row(5, "m5"), Row(4, "m4")), merged)
    }

    @Test
    fun `the newer updatedAt wins when both copies carry one`() {
        assertEquals(
            listOf(Row(1, "room", 20)),
            merge(listOf(Row(1, "room", 20)), listOf(Row(1, "mirror", 10)), stamped = true)
        )
        assertEquals(
            listOf(Row(1, "mirror", 30)),
            merge(listOf(Row(1, "room", 20)), listOf(Row(1, "mirror", 30)), stamped = true)
        )
    }

    @Test
    fun `an equal or missing timestamp on either side falls back to the mirror`() {
        assertEquals(listOf(Row(1, "mirror", 10)), merge(listOf(Row(1, "room", 10)), listOf(Row(1, "mirror", 10)), stamped = true))
        assertEquals(listOf(Row(1, "mirror")), merge(listOf(Row(1, "room", 99)), listOf(Row(1, "mirror")), stamped = true))
        assertEquals(listOf(Row(1, "mirror", 1)), merge(listOf(Row(1, "room")), listOf(Row(1, "mirror", 1)), stamped = true))
    }

    @Test
    fun `a medication edit made here after the mirror's copy wins, an unstamped copy leaves the mirror's`() {
        val record = MedicationRecord(id = 4, name = "Oma", isCustom = true)
        val course = MedicationEntry(id = 5, medicationId = 4, startDate = "2026-06-01")
        val log = MedicationTakenLog(id = 6, medicationEntryId = 5, date = "2026-06-02")

        val (layer, logs) = mergeLocalAndMirrorMedication(
            MedicationLayer(listOf(course.copy(notes = "room", updatedAt = 300)), listOf(record.copy(dosage = "room", updatedAt = 300))),
            listOf(log.copy(takenByUid = "room", updatedAt = 300)),
            MedicationLayer(listOf(course.copy(notes = "mirror", updatedAt = 200)), listOf(record.copy(dosage = "mirror"))),
            listOf(log.copy(id = 99, takenByUid = "mirror", updatedAt = 300))
        )

        assertEquals(listOf("room"), layer.entries.map { it.notes })
        assertEquals("an unstamped mirror copy is not known to be older", listOf("mirror"), layer.records.map { it.dosage })
        assertEquals("a tie keeps the mirror's", listOf("mirror"), logs.map { it.takenByUid })
    }

    @Test
    fun `a zero stamp is unknown`() {
        assertEquals(null, 0L.knownStamp())
        assertEquals(5L, 5L.knownStamp())
    }

    @Test
    fun `a repeated id within one side keeps its first copy`() {
        val merged = merge(
            local = listOf(Row(1, "room-a"), Row(1, "room-b"), Row(2, "room2")),
            mirror = listOf(Row(2, "m2-a"), Row(2, "m2-b"), Row(3, "m3-a"), Row(3, "m3-b"))
        )
        assertEquals(listOf(Row(1, "room-a"), Row(2, "m2-a"), Row(3, "m3-a")), merged)
    }

    @Test
    fun `empty sides merge to the other side`() {
        assertEquals(emptyList<Row>(), merge(emptyList(), emptyList()))
        assertEquals(listOf(Row(1, "room")), merge(listOf(Row(1, "room")), emptyList()))
        assertEquals(listOf(Row(1, "mirror")), merge(emptyList(), listOf(Row(1, "mirror"))))
    }
}
