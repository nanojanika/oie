package ee.nano.data.remote

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import com.google.firebase.firestore.FieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreMappersTest {

    @Test
    fun `diaryEntryToFirestore embeds symptoms and allergens`() {
        val entry = DiaryEntry(
            id = 42L,
            date = "2026-06-21",
            timeSlot = TimeSlot.MORNING,
            hour = 9,
            overallSeverity = 7,
            notes = "itchy eyes",
            createdAt = 1234L
        )
        val symptoms = listOf(
            DiarySymptom(diaryEntryId = 42L, symptomId = 3L, severity = 4)
        )
        val symptomRecords = listOf(
            SymptomRecord(id = 3L, nameEt = "Kohandatud sümptom", icon = "🫁", isCustom = true)
        )
        val allergens = listOf(
            AllergenEntry(
                diaryEntryId = 42L,
                name = "Dust",
                category = AllergenCategory.DUST,
                severity = 5
            )
        )

        val data = diaryEntryToFirestore(entry, symptoms, allergens, symptomRecords)

        assertEquals("2026-06-21", data["date"])
        assertEquals(TimeSlot.MORNING.name, data["timeSlot"])
        assertEquals(9, data["hour"])
        assertEquals(7, data["overallSeverity"])
        assertEquals("itchy eyes", data["notes"])
        assertEquals(FieldValue.serverTimestamp(), data["createdAt"])

        val symptomMaps = data["symptoms"] as List<*>
        assertEquals(1, symptomMaps.size)
        val symptomMap = symptomMaps.first() as Map<*, *>
        assertEquals(3L, symptomMap["symptomId"])
        assertEquals(4, symptomMap["severity"])
        assertEquals("Kohandatud sümptom", symptomMap["nameEt"])
        assertEquals("🫁", symptomMap["icon"])
        assertEquals(true, symptomMap["isCustom"])

        val allergenMaps = data["allergens"] as List<*>
        assertEquals(1, allergenMaps.size)
        val allergenMap = allergenMaps.first() as Map<*, *>
        assertEquals("Dust", allergenMap["name"])
        assertEquals(AllergenCategory.DUST.name, allergenMap["category"])
        assertEquals(5, allergenMap["severity"])
    }

    @Test
    fun `diaryEntryWithDetailsFromFirestore restores full diary details`() {
        val parsed = diaryEntryWithDetailsFromFirestore(
            documentId = "42",
            data = mapOf(
                "date" to "2026-06-21",
                "timeSlot" to TimeSlot.EVENING.name,
                "hour" to null,
                "overallSeverity" to 6L,
                "notes" to "better later",
                "createdAt" to 9876L,
                "symptoms" to listOf(
                    mapOf(
                        "symptomId" to 11L,
                        "severity" to 2L,
                        "nameEt" to "Kohandatud sümptom",
                        "icon" to "🫁",
                        "isCustom" to true
                    )
                ),
                "allergens" to listOf(
                    mapOf("name" to "Milk", "category" to AllergenCategory.FOOD.name, "severity" to 3L)
                )
            )
        )

        assertNotNull(parsed)
        parsed!!
        assertEquals(42L, parsed.entry.id)
        assertEquals("2026-06-21", parsed.entry.date)
        assertEquals(TimeSlot.EVENING, parsed.entry.timeSlot)
        assertEquals(6, parsed.entry.overallSeverity)
        assertEquals("better later", parsed.entry.notes)
        assertEquals(9876L, parsed.entry.createdAt)
        assertEquals(listOf(DiarySymptom(42L, 11L, 2)), parsed.symptoms)
        assertEquals(
            listOf(SymptomRecord(11L, "Kohandatud sümptom", "🫁", true)),
            parsed.symptomRecords
        )
        assertEquals(
            listOf(AllergenEntry(diaryEntryId = 42L, name = "Milk", category = AllergenCategory.FOOD, severity = 3)),
            parsed.allergens
        )
    }

    @Test
    fun `legacy diary symptom without metadata remains readable`() {
        val parsed = diaryEntryWithDetailsFromFirestore(
            documentId = "42",
            data = mapOf(
                "date" to "2026-06-21",
                "symptoms" to listOf(mapOf("symptomId" to 11L, "severity" to 2L))
            )
        )!!

        assertEquals(listOf(DiarySymptom(42L, 11L, 2)), parsed.symptoms)
        assertTrue(parsed.symptomRecords.isEmpty())
    }
}
