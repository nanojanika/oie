package ee.nano.data.remote

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import com.google.firebase.firestore.DocumentSnapshot as NativeDocumentSnapshot
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.Timestamp
import dev.gitlive.firebase.firestore.invoke
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        assertEquals(Timestamp(1L, 234_000_000), data["createdAt"])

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
    fun `the diary reader restores full diary details`() {
        val parsed = readDiary(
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
    fun `one malformed symptom or allergen is skipped and the rest of the list kept`() {
        val parsed = readDiary(
            documentId = "42",
            data = mapOf(
                "date" to "2026-06-21",
                "symptoms" to listOf(
                    mapOf("symptomId" to 11L, "severity" to 2L, "nameEt" to "Oma", "isCustom" to true),
                    "not a symptom",
                    mapOf("symptomId" to "abc", "severity" to 3L),
                    mapOf("symptomId" to 12L, "severity" to 4L, "nameEt" to 5L)
                ),
                "allergens" to listOf(
                    mapOf("name" to 1L, "category" to AllergenCategory.FOOD.name),
                    mapOf("name" to "Milk", "category" to "NOT_A_CATEGORY", "severity" to 3L)
                )
            )
        )!!

        assertEquals(listOf(DiarySymptom(42L, 11L, 2), DiarySymptom(42L, 12L, 4)), parsed.symptoms)
        assertEquals(listOf(SymptomRecord(11L, "Oma", "", true)), parsed.symptomRecords)
        assertEquals(listOf(AllergenEntry(diaryEntryId = 42L, name = "Milk", category = AllergenCategory.OTHER, severity = 3)), parsed.allergens)
    }

    @Test
    fun `a diary list that is no list reads as empty and keeps the entry`() {
        val parsed = readDiary("42", mapOf("date" to "2026-06-21", "notes" to "kevad", "symptoms" to "x", "allergens" to 3L))!!

        assertEquals("kevad", parsed.entry.notes)
        assertTrue(parsed.symptoms.isEmpty() && parsed.allergens.isEmpty())
    }

    @Test
    fun `legacy diary symptom without metadata remains readable`() {
        val parsed = readDiary(
            documentId = "42",
            data = mapOf(
                "date" to "2026-06-21",
                "symptoms" to listOf(mapOf("symptomId" to 11L, "severity" to 2L))
            )
        )!!

        assertEquals(listOf(DiarySymptom(42L, 11L, 2)), parsed.symptoms)
        assertTrue(parsed.symptomRecords.isEmpty())
    }

    @Test
    fun `an unrated symptom is uploaded without severity and reads back as not rated`() {
        val entry = DiaryEntry(id = 42L, date = "2026-06-21", createdAt = 1_000L)
        val data = diaryEntryToFirestore(entry, listOf(DiarySymptom(42L, 11L, null)), emptyList())

        @Suppress("UNCHECKED_CAST")
        val symptomMap = (data["symptoms"] as List<Map<String, Any?>>).single()
        assertFalse("no severity key for an unrated symptom", "severity" in symptomMap)

        val parsed = readDiary("42", data)!!
        assertEquals(listOf(DiarySymptom(42L, 11L, null)), parsed.symptoms)
    }

    @Test
    fun `a synced severity off the 1 to 5 scale reads as not rated`() {
        val parsed = readDiary(
            documentId = "42",
            data = mapOf(
                "date" to "2026-06-21",
                "symptoms" to listOf(
                    mapOf("symptomId" to 11L, "severity" to 7L),
                    mapOf("symptomId" to 12L, "severity" to 0L),
                    mapOf("symptomId" to 13L, "severity" to 5L)
                )
            )
        )!!

        assertEquals(listOf(null, null, 5), parsed.symptoms.map { it.severity })
    }

    private fun snapshot(docId: String, fields: Map<String, Any?>): DocumentSnapshot {
        val stored = fields.mapValues { (_, value) ->
            if (value is Timestamp) com.google.firebase.Timestamp(value.seconds, value.nanoseconds) else value
        }
        val snap = mockk<NativeDocumentSnapshot>()
        every { snap.id } returns docId
        every { snap.get(any<String>()) } answers { stored[firstArg<String>()] }
        every { snap.get(any<String>(), any<NativeDocumentSnapshot.ServerTimestampBehavior>()) } answers { stored[firstArg<String>()] }
        every { snap.data } returns stored
        return DocumentSnapshot.invoke(snap)
    }

    private fun readDiary(documentId: String, data: Map<String, Any?>): DiaryEntryWithDetails? =
        snapshot(documentId, data).toDiaryEntryWithDetails()

    @Test
    fun `diary entry carries its station through a write and read round trip`() {
        val entry = DiaryEntry(
            id = 42L, date = "2026-06-21", timeSlot = TimeSlot.MORNING, hour = 9,
            overallSeverity = 7, notes = "itchy eyes", createdAt = 1234L, stationId = 29
        )

        val wire = diaryEntryToFirestore(entry, emptyList(), emptyList())
        assertEquals(29, wire["stationId"])

        val parsed = readDiary("42", wire + mapOf("createdAt" to 1234L))!!
        assertEquals(29, parsed.entry.stationId)
    }

    @Test
    fun `diary entry reads a station delivered as Long`() {
        val tartuIdAsFirestoreDeliversIt: Long = 29L
        val parsed = readDiary(
            documentId = "42",
            data = mapOf("date" to "2026-06-21", "stationId" to tartuIdAsFirestoreDeliversIt)
        )!!

        assertEquals(29, parsed.entry.stationId)
    }

    @Test
    fun `diary entry without a station reads as Tallinn`() {
        val parsed = readDiary(
            documentId = "42",
            data = mapOf("date" to "2026-06-21")
        )!!

        assertEquals(23, parsed.entry.stationId)
    }

    @Test
    fun `diary entry with an unrecognised station reads as Tallinn`() {
        val parsed = readDiary(
            documentId = "42",
            data = mapOf("date" to "2026-06-21", "stationId" to 99L)
        )!!

        assertEquals(23, parsed.entry.stationId)
    }

    @Test
    fun `quick mark carries its station through a write and read round trip`() {
        val mark = QuickMark(
            id = 7L, date = "2026-06-21", timeSlot = TimeSlot.MORNING,
            hour = 9, icon = "🤧", createdAt = 1234L, stationId = 29
        )

        val wire = quickMarkToFirestore(mark)
        assertEquals(29, wire["stationId"])

        val parsed = snapshot("7", wire + mapOf("createdAt" to 1234L)).toQuickMark()!!
        assertEquals(29, parsed.stationId)
    }

    @Test
    fun `quick mark without a station reads as Tallinn`() {
        val parsed = snapshot(
            "7",
            mapOf("date" to "2026-06-21", "timeSlot" to TimeSlot.MORNING.name, "icon" to "🤧", "createdAt" to 1234L)
        ).toQuickMark()!!

        assertEquals(23, parsed.stationId)
    }

    @Test
    fun `quick mark with an unrecognised station reads as Tallinn`() {
        val parsed = snapshot(
            "7",
            mapOf(
                "date" to "2026-06-21", "timeSlot" to TimeSlot.MORNING.name,
                "icon" to "🤧", "createdAt" to 1234L, "stationId" to 99L
            )
        ).toQuickMark()!!

        assertEquals(23, parsed.stationId)
    }

    @Test
    fun `day mark carries its station through a write and read round trip`() {
        val mark = SymptomMark(id = 5L, date = "2026-06-21", notes = "rough day", createdAt = 1234L, stationId = 29)

        val wire = symptomMarkToFirestore(mark)
        assertEquals(29, wire["stationId"])

        val parsed = snapshot("5", wire + mapOf("createdAt" to 1234L)).toSymptomMark()!!
        assertEquals(29, parsed.stationId)
    }

    @Test
    fun `a day mark carries its marked flag and one written before the flag reads as marked`() {
        val noteOnly = SymptomMark(id = 5L, date = "2026-06-21", notes = "köhib", createdAt = 1234L, marked = false)

        assertEquals(false, symptomMarkToFirestore(noteOnly)["marked"])
        assertEquals(true, symptomMarkToFirestore(noteOnly.copy(marked = true))["marked"])
        assertEquals(false, snapshot("5", symptomMarkToFirestore(noteOnly) + mapOf("createdAt" to 1234L)).toSymptomMark()!!.marked)
        assertEquals(true, snapshot("5", mapOf("date" to "2026-06-21", "createdAt" to 1234L)).toSymptomMark()!!.marked)
    }

    @Test
    fun `day mark without a station reads as Tallinn`() {
        val parsed = snapshot("5", mapOf("date" to "2026-06-21", "createdAt" to 1234L)).toSymptomMark()!!

        assertEquals(23, parsed.stationId)
    }

    @Test
    fun `day mark with an unrecognised station reads as Tallinn`() {
        val parsed = snapshot(
            "5",
            mapOf("date" to "2026-06-21", "createdAt" to 1234L, "stationId" to 99L)
        ).toSymptomMark()!!

        assertEquals(23, parsed.stationId)
    }

    @Test
    fun `a managed dependent's day mark is written by the same mapper as the owner's`() {
        val mark = SymptomMark(id = 5L, date = "2026-06-21", notes = "", createdAt = 1234L, stationId = 25)

        assertEquals(25, symptomMarkToFirestore(mark)["stationId"])
    }

    @Test
    fun `no mark payload drops a field an older build depends on`() {
        val entryKeys = diaryEntryToFirestore(
            DiaryEntry(id = 1L, date = "2026-06-21", createdAt = 1L),
            emptyList(), emptyList()
        ).keys
        assertTrue(
            entryKeys.containsAll(
                listOf("date", "timeSlot", "hour", "overallSeverity", "notes", "createdAt", "symptoms", "allergens")
            )
        )

        val quickKeys = quickMarkToFirestore(
            QuickMark(id = 1L, date = "2026-06-21", timeSlot = TimeSlot.MORNING, icon = "🤧", createdAt = 1L)
        ).keys
        assertTrue(quickKeys.containsAll(listOf("date", "timeSlot", "hour", "icon", "createdAt")))

        val dayKeys = symptomMarkToFirestore(
            SymptomMark(id = 1L, date = "2026-06-21", notes = "", createdAt = 1L)
        ).keys
        assertTrue(dayKeys.containsAll(listOf("date", "notes", "createdAt")))
    }

    @Test
    fun `both mark payloads carry the station`() {
        val quick = quickMarkToFirestore(
            QuickMark(id = 1L, date = "2026-06-21", timeSlot = TimeSlot.MORNING, icon = "🤧", createdAt = 1L, stationId = 29)
        )
        assertEquals(29, quick["stationId"])

        val day = symptomMarkToFirestore(
            SymptomMark(id = 1L, date = "2026-06-21", notes = "", createdAt = 1L, stationId = 29)
        )
        assertEquals(29, day["stationId"])
    }

    @Test
    fun `a quick mark correction leaves createdAt to the server's existing value`() {
        val mark = QuickMark(
            id = 1L, date = "2026-06-21", timeSlot = TimeSlot.MORNING,
            hour = 9, icon = "🤧", createdAt = 1L, stationId = 29
        )

        val correction = quickMarkToFirestore(mark, isCorrection = true)
        assertFalse(
            "A correction must not re-stamp createdAt.",
            correction.containsKey("createdAt")
        )
        assertEquals(29, correction["stationId"])
        assertEquals("🤧", correction["icon"])

        assertTrue(quickMarkToFirestore(mark).containsKey("createdAt"))
    }

    @Test
    fun `a day mark keeps its createdAt through a write and read round trip`() {
        val recordedAt = 1_750_489_261_789L
        val mark = SymptomMark(id = 5L, date = "2026-06-21", notes = "rough day", createdAt = recordedAt)

        val parsed = snapshot("5", symptomMarkToFirestore(mark)).toSymptomMark()!!

        assertEquals(recordedAt, parsed.createdAt)
    }

    @Test
    fun `an edited day mark writes its original createdAt`() {
        val recordedAt = 1_750_489_261_789L
        val original = SymptomMark(id = 5L, date = "2026-06-21", notes = "", createdAt = recordedAt, stationId = 23)
        val edited = original.copy(notes = "worse after lunch", stationId = 29)

        assertEquals(symptomMarkToFirestore(original)["createdAt"], symptomMarkToFirestore(edited)["createdAt"])
        assertEquals(recordedAt, snapshot("5", symptomMarkToFirestore(edited)).toSymptomMark()!!.createdAt)
    }

    @Test
    fun `a diary entry keeps its createdAt through a write and read round trip`() {
        val recordedAt = 1_750_489_261_789L
        val entry = DiaryEntry(id = 42L, date = "2026-06-21", createdAt = recordedAt)

        val parsed = readDiary("42", diaryEntryToFirestore(entry, emptyList(), emptyList()))!!

        assertEquals(recordedAt, parsed.entry.createdAt)
    }

    @Test
    fun `an edited diary entry writes its original createdAt`() {
        val recordedAt = 1_750_489_261_789L
        val original = DiaryEntry(id = 42L, date = "2026-06-21", overallSeverity = 3, createdAt = recordedAt)
        val edited = original.copy(overallSeverity = 8, notes = "itchy eyes")
        val editedWire = diaryEntryToFirestore(
            edited,
            listOf(DiarySymptom(diaryEntryId = 42L, symptomId = 3L, severity = 4)),
            listOf(AllergenEntry(diaryEntryId = 42L, name = "Dust", category = AllergenCategory.DUST, severity = 5))
        )

        assertEquals(diaryEntryToFirestore(original, emptyList(), emptyList())["createdAt"], editedWire["createdAt"])
        assertEquals(recordedAt, readDiary("42", editedWire)!!.entry.createdAt)
    }

    @Test
    fun `the timestamp helper splits pre-1970 millis without negative nanos`() {
        assertEquals(Timestamp(-2L, 999_000_000), firestoreTimestampOf(-1_001L))
    }

    @Test
    fun `an implausible createdAt falls back to the server clock instead of 1970 or a failed upload`() {
        listOf(0L, -1_001L, Long.MAX_VALUE).forEach { bad ->
            assertEquals(
                "createdAt=$bad",
                dev.gitlive.firebase.firestore.FieldValue.serverTimestamp,
                symptomMarkToFirestore(SymptomMark(id = 1L, date = "2026-06-01", createdAt = bad))["createdAt"]
            )
            assertEquals(
                "createdAt=$bad",
                dev.gitlive.firebase.firestore.FieldValue.serverTimestamp,
                diaryEntryToFirestore(DiaryEntry(id = 1L, date = "2026-06-01", createdAt = bad), emptyList(), emptyList())["createdAt"]
            )
        }
    }

    private val course = MedicationEntry(
        id = 51L, medicationId = 41L, startDate = "2026-05-01", endDate = "2026-05-31",
        notes = "after breakfast", createdAt = 1_750_489_261_789L, reminderEnabled = true,
        reminderIntervalDays = 2, reminderTime = "08:30", targetUid = "kid",
        reminderType = ReminderType.WEEKDAYS, reminderWeekdays = "1,3", updatedAt = 7_002L
    )

    private val medication = MedicationRecord(
        id = 41L, name = "Zyrtec", dosage = "10 mg", category = MedicationCategory.NASAL_SPRAY,
        icon = "👃", isCustom = true, targetUid = "kid", createdAt = 1_750_489_261_789L, updatedAt = 7_001L
    )

    @Test
    fun `a medication course round-trips through its payload and reader`() {
        val parsed = snapshot("51", stored(medicationEntryToFirestore(course, today = "2026-05-10"))).toMedicationEntry()

        assertEquals(course.copy(remoteId = 51L), parsed)
    }

    @Test
    fun `an edited medication course writes its original createdAt`() {
        val edited = course.copy(notes = "before bed", endDate = "2026-06-30")

        assertEquals(firestoreTimestampOf(course.createdAt), medicationEntryToFirestore(edited, today = "2026-05-10")["createdAt"])
        assertEquals(course.createdAt, snapshot("51", stored(medicationEntryToFirestore(edited, "2026-05-10"))).toMedicationEntry()!!.createdAt)
    }

    @Test
    fun `a medication course with an implausible createdAt falls back to the server clock`() {
        assertEquals(FieldValue.serverTimestamp, medicationEntryToFirestore(course.copy(createdAt = 0L), "2026-05-10")["createdAt"])
    }

    @Test
    fun `a medication round-trips through its payload and reader, its createdAt kept on every upload`() {
        assertEquals(medication, snapshot("41", stored(medicationRecordToFirestore(medication))).toMedicationRecord())
        assertEquals(medication, snapshot("41", stored(medicationRecordToFirestore(medication.copy(name = "edited")))).toMedicationRecord()?.copy(name = medication.name))
        assertEquals(FieldValue.serverTimestamp, medicationRecordToFirestore(medication.copy(createdAt = 0L))["createdAt"])
    }

    @Test
    fun `a medication with an unknown category reads as other`() {
        val wire = stored(medicationRecordToFirestore(medication)) + ("category" to "TABLET")

        assertEquals(MedicationCategory.OTHER, snapshot("41", wire).toMedicationRecord()?.category)
    }

    @Test
    fun `a taken log round-trips through its payload and reader with the server's takenAt`() {
        val log = MedicationTakenLog(id = 61L, medicationEntryId = 51L, date = "2026-05-04", takenAt = 1L, takenByUid = "me", updatedAt = 7_003L)

        val parsed = snapshot("61", stored(medicationTakenLogToFirestore(log))).toMedicationTakenLog()

        assertEquals(log.copy(takenAt = SERVER_NOW), parsed)
    }

    @Test
    fun `no medication payload drops a field an older build depends on`() {
        assertTrue(
            medicationEntryToFirestore(course, "2026-05-10").keys.containsAll(
                listOf(
                    "medicationId", "startDate", "endDate", "status", "notes", "createdAt", "reminderEnabled",
                    "reminderIntervalDays", "reminderTime", "targetUid", "reminderType", "reminderWeekdays"
                )
            )
        )
        assertTrue(
            medicationRecordToFirestore(medication).keys
                .containsAll(listOf("name", "dosage", "category", "icon", "isCustom", "targetUid", "createdAt"))
        )
        assertTrue(
            medicationTakenLogToFirestore(MedicationTakenLog(medicationEntryId = 51L, date = "2026-05-04")).keys
                .containsAll(listOf("medicationEntryId", "date", "takenAt", "takenByUid"))
        )
    }

    @Test
    fun `a medication course carries the status on the upload day as its enum name`() {
        assertEquals(MedicationStatus.COMPLETED.name, medicationEntryToFirestore(course, today = "2026-06-01")["status"])
        assertEquals(MedicationStatus.PLANNED.name, medicationEntryToFirestore(course, today = "2026-04-01")["status"])
    }

    @Test
    fun `a day mark - a diary entry and a course carry their author on the wire and read it back`() {
        val mark = SymptomMark(id = 5L, date = "2026-06-21", createdAt = 1234L, authorUid = "parent-uid")
        val entry = DiaryEntry(id = 42L, date = "2026-06-21", createdAt = 1234L, authorUid = "parent-uid")
        val course = MedicationEntry(id = 51L, medicationId = 7L, startDate = "2026-05-01", createdAt = 1234L, authorUid = "parent-uid")

        val markWire = symptomMarkToFirestore(mark)
        val entryWire = diaryEntryToFirestore(entry, emptyList(), emptyList())
        val courseWire = medicationEntryToFirestore(course, today = "2026-05-10")

        assertEquals(listOf("parent-uid", "parent-uid", "parent-uid"), listOf(markWire, entryWire, courseWire).map { it["authorUid"] })
        assertEquals("parent-uid", snapshot("5", markWire + mapOf("createdAt" to 1234L)).toSymptomMark()!!.authorUid)
        assertEquals("parent-uid", readDiary("42", entryWire + mapOf("createdAt" to 1234L))!!.entry.authorUid)
        assertEquals("parent-uid", snapshot("51", courseWire + mapOf("createdAt" to 1234L)).toMedicationEntry()!!.authorUid)
    }

    @Test
    fun `a record without an author has no author key and an older document reads as no author`() {
        val markWire = symptomMarkToFirestore(SymptomMark(id = 5L, date = "2026-06-21", createdAt = 1234L))
        val entryWire = diaryEntryToFirestore(DiaryEntry(id = 42L, date = "2026-06-21", createdAt = 1234L), emptyList(), emptyList())
        val courseWire = medicationEntryToFirestore(MedicationEntry(id = 51L, medicationId = 7L, startDate = "2026-05-01", createdAt = 1234L), "2026-05-10")

        listOf(markWire, entryWire, courseWire).forEach { assertFalse("authorUid" in it.keys) }
        assertNull(snapshot("5", mapOf("date" to "2026-06-21", "createdAt" to 1234L)).toSymptomMark()!!.authorUid)
        assertNull(readDiary("42", mapOf("date" to "2026-06-21", "createdAt" to 1234L))!!.entry.authorUid)
        assertNull(
            snapshot("51", mapOf("medicationId" to 7L, "startDate" to "2026-05-01", "createdAt" to 1234L)).toMedicationEntry()!!.authorUid
        )
        assertNull(readDiary("42", mapOf("date" to "2026-06-21", "createdAt" to 1234L, "authorUid" to ""))!!.entry.authorUid)
    }

    @Test
    fun `quick marks - medication records and dose logs get no author key`() {
        assertFalse("authorUid" in quickMarkOutboxToFirestore(QuickMark(id = 1L, date = "2026-06-21", icon = "x", createdAt = 1234L)).keys)
        assertFalse("authorUid" in medicationRecordToFirestore(MedicationRecord(id = 7L, name = "Oma", createdAt = 1234L)).keys)
        val log = medicationTakenLogToFirestore(MedicationTakenLog(medicationEntryId = 51L, date = "2026-05-02", takenByUid = "parent-uid"))
        assertFalse("authorUid" in log.keys)
        assertEquals("parent-uid", log["takenByUid"])
    }

    private companion object {
        const val SERVER_NOW = 1_760_000_000_000L

        fun stored(wire: Map<String, Any?>): Map<String, Any?> = wire.mapValues { (_, value) ->
            when (value) {
                FieldValue.serverTimestamp -> firestoreTimestampOf(SERVER_NOW)
                is Int -> value.toLong()
                else -> value
            }
        }
    }
}
