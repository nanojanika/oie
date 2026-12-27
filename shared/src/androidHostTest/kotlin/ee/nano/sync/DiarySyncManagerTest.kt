package ee.nano.sync

import ee.nano.testsupport.AppLogRule
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeFirestore.Op
import ee.nano.testsupport.FakeFirestore.Write
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class DiarySyncManagerTest {

    @get:Rule
    val appLog = AppLogRule()

    private val fake = FakeFirestore()
    private val db = fake.db
    private val serverTimestamp = mockk<FieldValue>()
    private var rejections = 0
    private lateinit var manager: DiarySyncManager

    private fun runManagerTest(body: suspend TestScope.() -> Unit) = runTest {
        manager = DiarySyncManager(this) { rejections++ }
        body()
    }

    @Before
    fun setup() {
        stubAndroidLog()
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns serverTimestamp
    }

    @After
    fun tearDown() {
        unmockkStatic(FieldValue::class)
        unstubAndroidLog()
    }

    @Test
    fun `own quick mark is set under the owner's marks with a server createdAt`() = runManagerTest {
        manager.uploadQuickMark(db, ME, ME, quickMark, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$ME/quickMarks/11", quickMarkPayload + ("createdAt" to serverTimestamp))), fake.writes)
    }

    @Test
    fun `the outbox writes a quick mark whole, with its own recording time and its edit stamp`() = runManagerTest {
        manager.uploadQuickMarkAwait(db, ME, DEP, quickMark.copy(createdAt = CREATED_AT, updatedAt = 4_242L), isDependent = true)

        assertEquals(
            listOf(
                Write(
                    Op.SET, "marks/$ME/dependents/$DEP/quickMarks/11",
                    quickMarkPayload + ("createdAt" to CREATED_AT_TIMESTAMP) + ("updatedAt" to 4_242L)
                )
            ),
            fake.writes
        )
    }

    @Test
    fun `the outbox's quick mark write throws on failure and reports nothing`() = runManagerTest {
        fake.fail("marks/$ME/quickMarks/11", FakeFirestore.permissionDenied())

        assertTrue(runCatching { manager.uploadQuickMarkAwait(db, ME, ME, quickMark, isDependent = false) }.isFailure)
        assertEquals(emptyList<Write>(), fake.writes)
        assertEquals(0, rejections)
    }

    @Test
    fun `a stamped symptom mark and diary entry carry updatedAt, unstamped ones leave it out`() = runManagerTest {
        manager.uploadSymptomMarkAwait(db, ME, symptomMark.copy(updatedAt = 5_005L))
        manager.uploadSymptomMarkAwait(db, CHILD, symptomMark)

        assertEquals(
            listOf(
                Write(Op.SET, "marks/$ME/symptomMarks/21", symptomMarkPayload + ("updatedAt" to 5_005L)),
                Write(Op.SET, "marks/$CHILD/symptomMarks/21", symptomMarkPayload)
            ),
            fake.writes
        )
    }

    @Test
    fun `the outbox's day mark for a dependent goes under the parent's dependents, its own under the owner`() = runManagerTest {
        manager.uploadSymptomMarkAwait(db, ME, DEP, symptomMark, isDependent = true)
        manager.uploadSymptomMarkAwait(db, ME, ME, symptomMark, isDependent = false)

        assertEquals(
            listOf(
                Write(Op.SET, "marks/$ME/dependents/$DEP/symptomMarks/21", symptomMarkPayload),
                Write(Op.SET, "marks/$ME/symptomMarks/21", symptomMarkPayload)
            ),
            fake.writes
        )
    }

    @Test
    fun `an accepted plain upload is reported as sent, a failed one is not`() = runTest {
        val sent = mutableListOf<SentRecord>()
        val reporting = DiarySyncManager(this, { sent += it }) { rejections++ }
        fake.fail("marks/$ME/symptomMarks/21")

        reporting.uploadQuickMark(db, ME, ME, quickMark, isDependent = false)
        reporting.uploadSymptomMark(db, ME, ME, symptomMark, isDependent = false)
        reporting.uploadDiaryEntryFull(db, ME, ME, entry, emptyList(), emptyList(), emptyList(), isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(SentRecord.Quick(quickMark), SentRecord.Diary(entry, emptyList(), emptyList())), sent)
    }

    @Test
    fun `linked child quick mark is set under the child's marks`() = runManagerTest {
        manager.uploadQuickMark(db, ME, CHILD, quickMark, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$CHILD/quickMarks/11", quickMarkPayload + ("createdAt" to serverTimestamp))), fake.writes)
    }

    @Test
    fun `dependent quick mark is set under the parent's dependents`() = runManagerTest {
        manager.uploadQuickMark(db, ME, DEP, quickMark, isDependent = true)
        advanceUntilIdle()

        assertEquals(
            listOf(Write(Op.SET, "marks/$ME/dependents/$DEP/quickMarks/11", quickMarkPayload + ("createdAt" to serverTimestamp))),
            fake.writes
        )
    }

    @Test
    fun `quick mark correction merges without createdAt`() = runManagerTest {
        manager.uploadQuickMark(db, ME, ME, quickMark, isDependent = false, isCorrection = true)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$ME/quickMarks/11", quickMarkPayload, merge = true)), fake.writes)
    }

    @Test
    fun `quick mark deletes use the own and the dependent path`() = runManagerTest {
        manager.deleteQuickMarkRemoteAwait(db, ME, ME, 11L, isDependent = false)
        manager.deleteQuickMarkRemoteAwait(db, ME, DEP, 12L, isDependent = true)

        assertEquals(
            listOf(
                Write(Op.DELETE, "marks/$ME/quickMarks/11"),
                Write(Op.DELETE, "marks/$ME/dependents/$DEP/quickMarks/12")
            ),
            fake.writes
        )
    }

    @Test
    fun `symptom mark is set with its own recording time`() = runManagerTest {
        manager.uploadSymptomMark(db, ME, CHILD, symptomMark, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$CHILD/symptomMarks/21", symptomMarkPayload)), fake.writes)
    }

    @Test
    fun `a dependent's toggled symptom mark goes under the parent's dependents path and is reported as sent`() = runTest {
        val sent = mutableListOf<SentRecord>()
        val reporting = DiarySyncManager(this, { sent += it }) { rejections++ }

        reporting.uploadSymptomMark(db, ME, DEP, symptomMark, isDependent = true)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$ME/dependents/$DEP/symptomMarks/21", symptomMarkPayload)), fake.writes)
        assertEquals(listOf(SentRecord.Symptom(symptomMark)), sent)
        assertEquals(0, rejections)
    }

    @Test
    fun `symptom mark delete removes the owner's document`() = runManagerTest {
        manager.deleteSymptomMarkRemoteAwait(db, ME, ME, 21L, isDependent = false)

        assertEquals(listOf(Write(Op.DELETE, "marks/$ME/symptomMarks/21")), fake.writes)
    }

    @Test
    fun `dependent symptom mark upload and delete use the parent's dependents path`() = runManagerTest {
        manager.uploadDependentSymptomMark(db, ME, DEP, symptomMark)
        advanceUntilIdle()
        manager.deleteSymptomMarkRemoteAwait(db, ME, DEP, 22L, isDependent = true)

        assertEquals(
            listOf(
                Write(Op.SET, "marks/$ME/dependents/$DEP/symptomMarks/21", symptomMarkPayload),
                Write(Op.DELETE, "marks/$ME/dependents/$DEP/symptomMarks/22")
            ),
            fake.writes
        )
    }

    @Test
    fun `own diary entry is set with embedded symptoms and allergens`() = runManagerTest {
        manager.uploadDiaryEntryFull(db, ME, ME, entry, symptoms, allergens, records, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$ME/diaryEntries/31", diaryPayload)), fake.writes)
    }

    @Test
    fun `dependent diary entry is set under the parent's dependents`() = runManagerTest {
        manager.uploadDiaryEntryFull(db, ME, DEP, entry, symptoms, allergens, records, isDependent = true)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$ME/dependents/$DEP/diaryEntries/31", diaryPayload)), fake.writes)
    }

    @Test
    fun `diary entry deletes use the own and the dependent path`() = runManagerTest {
        manager.deleteDiaryEntryRemoteAwait(db, ME, CHILD, 31L, isDependent = false)
        manager.deleteDiaryEntryRemoteAwait(db, ME, DEP, 32L, isDependent = true)

        assertEquals(
            listOf(
                Write(Op.DELETE, "marks/$CHILD/diaryEntries/31"),
                Write(Op.DELETE, "marks/$ME/dependents/$DEP/diaryEntries/32")
            ),
            fake.writes
        )
    }

    @Test
    fun `every diary upload rejected by the rules is reported once`() = runManagerTest {
        val cases: List<Pair<String, (DiarySyncManager) -> Unit>> = listOf(
            "marks/$ME/quickMarks/11" to { m -> m.uploadQuickMark(db, ME, ME, quickMark, isDependent = false) },
            "marks/$ME/dependents/$DEP/quickMarks/11" to { m -> m.uploadQuickMark(db, ME, DEP, quickMark, isDependent = true) },
            "marks/$CHILD/quickMarks/11" to { m -> m.uploadQuickMark(db, ME, CHILD, quickMark, isDependent = false, isCorrection = true) },
            "marks/$CHILD/symptomMarks/21" to { m -> m.uploadSymptomMark(db, ME, CHILD, symptomMark, isDependent = false) },
            "marks/$ME/diaryEntries/31" to { m -> m.uploadDiaryEntryFull(db, ME, ME, entry, symptoms, allergens, records, isDependent = false) },
            "marks/$ME/dependents/$DEP/diaryEntries/31" to { m -> m.uploadDiaryEntryFull(db, ME, DEP, entry, symptoms, allergens, records, isDependent = true) },
            "marks/$ME/dependents/$DEP/symptomMarks/21" to { m -> m.uploadDependentSymptomMark(db, ME, DEP, symptomMark) }
        )
        cases.forEach { (path, write) ->
            val before = rejections
            fake.fail(path, FakeFirestore.permissionDenied())

            write(manager)
            advanceUntilIdle()

            assertEquals(path, before + 1, rejections)
        }
        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `quick mark upload failing with a plain exception is only logged`() = runManagerTest {
        fake.fail("marks/$ME/dependents/$DEP/quickMarks/11")

        manager.uploadQuickMark(db, ME, DEP, quickMark, isDependent = true)
        advanceUntilIdle()

        assertEquals(0, rejections)
        assertTrue(fake.writes.isEmpty())
        assertEquals(1, appLog.count("DiarySyncManager", "QuickMark upload failed: offline"))
    }

    @Test
    fun `clear empties every flow`() = runManagerTest {
        populate()

        manager.clear()

        assertTrue(manager.childrenQuickMarks.value.isEmpty())
        assertTrue(manager.childrenDiaryEntries.value.isEmpty())
        assertTrue(manager.childrenDiaryDetails.value.isEmpty())
        assertTrue(manager.childrenSymptomMarks.value.isEmpty())
        assertTrue(manager.childrenEvidenceErrors.value.isEmpty())
        assertOwnEmpty()
        assertTrue(manager.dependentSymptomMarks.value.isEmpty())
        assertTrue(manager.dependentQuickMarks.value.isEmpty())
        assertTrue(manager.dependentDiaryDetails.value.isEmpty())
    }

    @Test
    fun `clearOwn empties only the own flows`() = runManagerTest {
        populate()

        manager.clearOwn()

        assertOwnEmpty()
        assertEquals(setOf(CHILD, OTHER_CHILD), manager.childrenQuickMarks.value.keys)
        assertEquals(setOf(DEP), manager.dependentQuickMarks.value.keys)
    }

    @Test
    fun `onChildRemoved keys out only that child`() = runManagerTest {
        populate()

        manager.onChildRemoved(CHILD)

        listOf(
            manager.childrenQuickMarks.value.keys,
            manager.childrenDiaryEntries.value.keys,
            manager.childrenDiaryDetails.value.keys,
            manager.childrenSymptomMarks.value.keys,
            manager.childrenEvidenceErrors.value.keys
        ).forEach { assertEquals(setOf(OTHER_CHILD), it) }
        assertEquals(listOf(symptomMark), manager.remoteOwnSymptomMarks.value)
        assertEquals(setOf(DEP), manager.dependentSymptomMarks.value.keys)
    }

    @Test
    fun `onDependentRemoved keys out only that dependent`() = runManagerTest {
        populate()
        manager.setDependentQuickMarks("dep2", listOf(quickMark))

        manager.onDependentRemoved(DEP)

        assertTrue(manager.dependentSymptomMarks.value.isEmpty())
        assertEquals(setOf("dep2"), manager.dependentQuickMarks.value.keys)
        assertTrue(manager.dependentDiaryDetails.value.isEmpty())
        assertEquals(setOf(CHILD, OTHER_CHILD), manager.childrenQuickMarks.value.keys)
    }

    @Test
    fun `clearing the last evidence error of a child drops the child's key`() = runManagerTest {
        manager.recordChildEvidenceError(CHILD, "quickMarks", RuntimeException("denied"))
        manager.recordChildEvidenceError(CHILD, "diaryEntries", IllegalStateException())

        assertEquals(mapOf("quickMarks" to "denied", "diaryEntries" to "IllegalStateException"), manager.childrenEvidenceErrors.value[CHILD])

        manager.clearChildEvidenceError(CHILD, "quickMarks")
        assertEquals(mapOf("diaryEntries" to "IllegalStateException"), manager.childrenEvidenceErrors.value[CHILD])

        manager.clearChildEvidenceError(CHILD, "diaryEntries")
        assertTrue(manager.childrenEvidenceErrors.value.isEmpty())
    }

    @Test
    fun `parallel deliveries for different children are all kept`() {
        repeat(ROUNDS) {
            val manager = DiarySyncManager(TestScope())
            val details = listOf(DiaryEntryWithDetails(entry, symptoms, allergens, records))
            val children = (1..DELIVERIES).map { "kid$it" }

            inParallel(children.flatMap { child ->
                listOf({ manager.setChildrenQuickMarks(child, listOf(quickMark)) }, { manager.setChildrenDiaryDetails(child, details) })
            })

            assertEquals(children.toSet(), manager.childrenQuickMarks.value.keys)
            assertEquals(children.toSet(), manager.childrenDiaryDetails.value.keys)
            assertEquals(children.toSet(), manager.childrenDiaryEntries.value.keys)
        }
    }

    @Test
    fun `a removal racing other children's deliveries loses none of them`() {
        repeat(ROUNDS) {
            val manager = DiarySyncManager(TestScope())
            val removed = (1..DELIVERIES / 2).map { "gone$it" }
            removed.forEach { manager.setDependentQuickMarks(it, listOf(quickMark)) }
            val kept = (1..DELIVERIES / 2).map { "dep$it" }

            inParallel(kept.map { { manager.setDependentQuickMarks(it, listOf(quickMark)) } } + removed.map { { manager.onDependentRemoved(it) } })

            assertEquals(kept.toSet(), manager.dependentQuickMarks.value.keys)
        }
    }

    @Test
    fun `parallel evidence errors of one child are all recorded`() {
        repeat(ROUNDS) {
            val manager = DiarySyncManager(TestScope())
            val sources = (1..DELIVERIES).map { "source$it" }

            inParallel(sources.map { { manager.recordChildEvidenceError(CHILD, it, RuntimeException(it)) } })

            assertEquals(sources.associateWith { it }, manager.childrenEvidenceErrors.value[CHILD])
        }
    }

    private fun inParallel(tasks: List<() -> Unit>) {
        val pool = Executors.newFixedThreadPool(THREADS)
        try {
            val start = CountDownLatch(1)
            val futures = tasks.map { task -> pool.submit { start.await(); task() } }
            start.countDown()
            futures.forEach { it.get(10, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun populate() {
        val details = DiaryEntryWithDetails(entry, symptoms, allergens, records)
        listOf(CHILD, OTHER_CHILD).forEach { child ->
            manager.setChildrenQuickMarks(child, listOf(quickMark))
            manager.setChildrenSymptomMarks(child, listOf(symptomMark))
            manager.setChildrenDiaryDetails(child, listOf(details))
            manager.recordChildEvidenceError(child, "quickMarks", RuntimeException("denied"))
        }
        manager.setOwnQuickMarks(listOf(quickMark))
        manager.setOwnSymptomMarks(listOf(symptomMark))
        manager.setOwnDiaryDetails(listOf(details))
        manager.setDependentQuickMarks(DEP, listOf(quickMark))
        manager.setDependentSymptomMarks(DEP, listOf(symptomMark))
        manager.setDependentDiaryDetails(DEP, listOf(details))
    }

    private fun assertOwnEmpty() {
        assertTrue(manager.remoteOwnSymptomMarks.value.isEmpty())
        assertTrue(manager.remoteOwnQuickMarks.value.isEmpty())
        assertTrue(manager.remoteOwnDiaryEntries.value.isEmpty())
        assertTrue(manager.remoteOwnDiaryDetails.value.isEmpty())
    }

    @Test
    fun `the writer's own author and a record without one are written whole as before`() = runManagerTest {
        manager.uploadSymptomMarkAwait(db, ME, CHILD, symptomMark.copy(authorUid = ME), isDependent = false)
        manager.uploadSymptomMarkAwait(db, ME, DEP, symptomMark, isDependent = true)

        assertEquals(
            listOf(
                Write(Op.SET, "marks/$CHILD/symptomMarks/21", symptomMarkPayload + ("authorUid" to ME)),
                Write(Op.SET, "marks/$ME/dependents/$DEP/symptomMarks/21", symptomMarkPayload)
            ),
            fake.writes
        )
    }

    @Test
    fun `another person's author is never sent - the write merges so the stored author stays`() = runManagerTest {
        fake.seed("marks/$CHILD/symptomMarks/21", symptomMarkPayload + ("authorUid" to CHILD))

        manager.uploadSymptomMarkAwait(db, ME, CHILD, symptomMark.copy(notes = "edited by the parent", authorUid = CHILD), isDependent = false)
        manager.uploadSymptomMark(db, ME, CHILD, symptomMark.copy(id = 22L, authorUid = CHILD), isDependent = false)
        advanceUntilIdle()

        assertEquals(
            listOf(
                Write(Op.SET, "marks/$CHILD/symptomMarks/21", symptomMarkPayload + ("notes" to "edited by the parent"), merge = true),
                Write(Op.SET, "marks/$CHILD/symptomMarks/22", symptomMarkPayload, merge = true)
            ),
            fake.writes
        )
        assertEquals(CHILD, fake.data("marks/$CHILD/symptomMarks/21")?.get("authorUid"))
        assertEquals("edited by the parent", fake.data("marks/$CHILD/symptomMarks/21")?.get("notes"))
        assertEquals(false, fake.data("marks/$CHILD/symptomMarks/22")?.containsKey("authorUid"))
    }

    @Test
    fun `a diary entry made by someone else keeps its author when another person saves it`() = runManagerTest {
        val entry = DiaryEntry(id = 31L, date = "2026-05-02", createdAt = CREATED_AT, authorUid = CHILD)
        fake.seed("marks/$CHILD/diaryEntries/31", mapOf("date" to "2026-05-02", "authorUid" to CHILD))

        manager.uploadDiaryEntryFullAwait(db, ME, CHILD, entry.copy(notes = "lisatud"), emptyList(), emptyList(), emptyList(), isDependent = false)
        manager.uploadDiaryEntryFullAwait(db, CHILD, CHILD, entry.copy(notes = "oma"), emptyList(), emptyList(), emptyList(), isDependent = false)

        assertEquals(listOf(true, false), fake.writes.map { it.merge })
        assertEquals(listOf(false, true), fake.writes.map { "authorUid" in it.data.orEmpty().keys })
        assertEquals(CHILD, fake.data("marks/$CHILD/diaryEntries/31")?.get("authorUid"))
    }

    private companion object {
        const val ME = "me"
        const val CHILD = "kid"
        const val OTHER_CHILD = "kid2"
        const val DEP = "dep1"
        const val ROUNDS = 20
        const val DELIVERIES = 200
        const val THREADS = 8
        const val CREATED_AT = 1_758_000_000_123L
        val CREATED_AT_TIMESTAMP = Timestamp(1_758_000_000L, 123_000_000)

        val quickMark = QuickMark(id = 11L, date = "2026-05-01", timeSlot = TimeSlot.HOURLY, hour = 9, icon = "🌞", stationId = 23)
        val quickMarkPayload = mapOf<String, Any?>(
            "date" to "2026-05-01", "timeSlot" to "HOURLY", "hour" to 9, "icon" to "🌞", "stationId" to 23
        )

        val symptomMark = SymptomMark(id = 21L, date = "2026-05-02", notes = "itchy", createdAt = CREATED_AT, stationId = 5)
        val symptomMarkPayload = mapOf<String, Any?>(
            "date" to "2026-05-02", "notes" to "itchy", "stationId" to 5, "createdAt" to CREATED_AT_TIMESTAMP, "marked" to true
        )

        val entry = DiaryEntry(
            id = 31L, date = "2026-05-03", timeSlot = TimeSlot.MORNING, overallSeverity = 7,
            notes = "windy", createdAt = CREATED_AT, stationId = 23
        )
        val symptoms = listOf(DiarySymptom(31L, symptomId = 4L, severity = 2), DiarySymptom(31L, symptomId = 5L, severity = 3))
        val allergens = listOf(AllergenEntry(diaryEntryId = 31L, name = "Kass", category = AllergenCategory.ANIMAL, severity = 4))
        val records = listOf(SymptomRecord(id = 4L, nameEt = "Nohu", icon = "🤧", isCustom = true))
        val diaryPayload = mapOf<String, Any?>(
            "date" to "2026-05-03",
            "timeSlot" to "MORNING",
            "hour" to null,
            "overallSeverity" to 7,
            "notes" to "windy",
            "stationId" to 23,
            "createdAt" to CREATED_AT_TIMESTAMP,
            "symptoms" to listOf(
                mapOf("symptomId" to 4L, "severity" to 2, "nameEt" to "Nohu", "icon" to "🤧", "isCustom" to true),
                mapOf<String, Any>("symptomId" to 5L, "severity" to 3)
            ),
            "allergens" to listOf(mapOf("name" to "Kass", "category" to "ANIMAL", "severity" to 4))
        )
    }
}
