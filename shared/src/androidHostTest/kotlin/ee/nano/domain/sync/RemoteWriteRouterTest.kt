package ee.nano.domain.sync

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.sync.SYNC_VIEW_MODEL_LOG_TAG
import ee.nano.sync.SyncTarget
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.remoteCleanupFlusher
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.virtualTimeAppScope
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import ee.nano.domain.repository.IPendingCleanupRepository
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteWriteRouterTest {

    @get:Rule
    val appLog = AppLogRule()

    private val profile = FakeUserProfileRepository()
    private val personCache = FakePersonCacheRepository(profile)
    private val sync = FakeSyncRoles().apply {
        currentUid.value = "me"
        linkedChildren.value = listOf(LinkedChild("child", "Mia", "🐱", 0))
        dependents.value = listOf(DependentPerson("dep", "Isa", "👴", 0))
        remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 4L, date = DAY))
    }
    private val catalog = FakeSymptomCatalogRepository()
    private val queue = FakePendingCleanupRepository()
    private val scheduler = TestCoroutineScheduler()
    private val clock = TestClock(CREATED_AT)
    private val router = remoteWriteRouter(
        sync,
        profile,
        personCache,
        catalog,
        currentStationId = { 23 },
        remoteDeletes = remoteCleanupFlusher(sync, profile, queue, scope = virtualTimeAppScope(scheduler), clock = { DELETED_AT }).remoteDeletes,
        clock = clock,
    )

    private val mark = SymptomMark(id = 1L, date = DAY)
    private val entry = MedicationEntry(id = 3L, medicationId = 5L, startDate = DAY)
    private val record = MedicationRecord(id = 5L, name = "Tilgad")
    private val log = MedicationTakenLog(id = 6L, medicationEntryId = 3L, date = DAY)

    private fun everyGatedWrite(target: String?): List<Pair<String, () -> Unit>> = listOf(
        "toggleDependentSymptomMark" to { router.toggleDependentSymptomMark(target ?: "dep", DAY) },
        "uploadDependentSymptomMark" to { router.uploadDependentSymptomMark(target ?: "dep", mark) },
        "deleteDependentSymptomMark" to { router.deleteDependentSymptomMark(target ?: "dep", 1L) },
        "onSymptomMarkToggled" to { router.onSymptomMarkToggled(target.orEmpty(), mark, null) },
        "uploadDiaryEntryFull" to { router.uploadDiaryEntryFull(DiaryEntry(id = 7L, date = DAY), emptyList(), emptyList(), emptyList(), target) },
        "uploadSavedDiaryEntry" to { runBlocking { router.uploadSavedDiaryEntry(DiaryEntry(id = 7L, date = DAY), emptyList(), emptyList(), target) } },
        "deleteDiaryEntryRemote" to { router.deleteDiaryEntryRemote(7L, target) },
        "uploadMedicationEntry" to { router.uploadMedicationEntry(entry, target, record) },
        "deleteMedicationEntryRemote" to { router.deleteMedicationEntryRemote(3L, target) },
        "uploadMedicationRecord" to { router.uploadMedicationRecord(record, target) },
        "deleteMedicationRecordRemote" to { router.deleteMedicationRecordRemote(5L, target) },
        "uploadMedicationTakenLog" to { router.uploadMedicationTakenLog(log, target) },
        "uploadOwnTakenFact" to { router.uploadOwnTakenFact(log, target) },
        "uploadTakenFactOnce" to { router.uploadTakenFactOnce(log, target) },
        "deleteMedicationTakenLogRemote" to { router.deleteMedicationTakenLogRemote(6L, target) },
        "deleteOwnRemoteSymptomMarkByDate" to { router.deleteOwnRemoteSymptomMarkByDate(DAY) },
        "updateChildSymptomMark" to { router.updateChildSymptomMark(target ?: "child", mark) },
        "toggleChildSymptomMark" to { router.toggleChildSymptomMark(target ?: "child", DAY) },
        "deleteConfirmedSymptomMark" to { router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.CHILD, target ?: "child", DAY, 1L, setOf(1L)) },
    )

    @Test
    fun `a closed own account makes every gated wrapper do nothing`() {
        profile.save(profile.get().copy(isInactive = true))

        everyGatedWrite(null).forEach { (name, write) ->
            write()
            assertEquals("$name wrote although the account is closed", emptyList<FakeSyncRoles.Call>(), sync.calls)
        }
    }

    @Test
    fun `a child the linked list does not confirm blocks every child-aimed wrapper and raises the rejection`() {
        personCache.savePersonType("gone", TYPE_CHILD)

        everyGatedWrite("gone").filterNot { it.first == "deleteOwnRemoteSymptomMarkByDate" }.forEach { (name, write) ->
            sync.calls.clear()
            write()
            assertEquals("$name was not gated", listOf(FakeSyncRoles.Call("reportWriteRejected")), sync.calls)
        }
    }

    @Test
    fun `an inactive linked child is blocked, a dependent never is`() {
        sync.linkedChildren.value = listOf(LinkedChild("child", "Mia", "🐱", 0, isInactive = true))

        router.uploadMedicationRecord(record, "child")
        router.uploadMedicationRecord(record, "dep")

        assertEquals(listOf(FakeSyncRoles.Call("reportWriteRejected"), FakeSyncRoles.Call("uploadMedicationRecord", listOf("dep", record))), sync.calls)
    }

    @Test
    fun `allowed writes go to the target or the own namespace`() {
        router.uploadMedicationRecord(record, null)
        router.uploadMedicationRecord(record, "child")
        router.onSymptomMarkToggled("", null, 9L)
        router.deleteOwnRemoteSymptomMarkByDate(DAY)

        assertEquals(
            listOf(
                FakeSyncRoles.Call("uploadMedicationRecord", listOf("me", record)),
                FakeSyncRoles.Call("uploadMedicationRecord", listOf("child", record)),
                FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L)),
                FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 4L)),
            ),
            sync.calls
        )
    }

    @Test
    fun `a mark toggled on for a child takes the preselected station`() {
        router.toggleChildSymptomMark("child", DAY)

        val uploaded = sync.calls.single().args[1] as SymptomMark
        assertEquals(DAY to 23, uploaded.date to uploaded.stationId)
    }

    @Test
    fun `a mark toggled on for a child or a managed person is stamped by the injected clock`() {
        router.toggleChildSymptomMark("child", DAY)
        clock.now = clock.now + 60.seconds
        router.toggleDependentSymptomMark("dep", DAY)

        val created = Instant.parse(CREATED_AT).toEpochMilliseconds()
        assertEquals(
            listOf("uploadSymptomMark" to "child", "uploadDependentSymptomMark" to "dep"),
            sync.calls.map {
                it.name to it.args.first { a -> a == "child" || a == "dep" }
            }
        )
        val stamps = sync.calls.map { call -> call.args.filterIsInstance<SymptomMark>().single().createdAt }
        assertEquals("read at each write", listOf(created, created + 60_000), stamps)
    }

    @Test
    fun `the card's confirmed delete removes the mark it opened on for each home and never adds one`() {
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(mark))
        sync.dependentSymptomMarks.value = mapOf("dep" to listOf(mark.copy(id = 8L)))

        assertEquals(listOf(mark), router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.CHILD, "child", DAY, 1L, setOf(1L)))
        assertEquals(listOf(8L), router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.DEPENDENT, "dep", DAY, 8L, setOf(8L)).map { it.id })
        assertEquals(listOf(4L), router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.OWN, null, DAY, 4L, setOf(4L)).map { it.id })
        assertEquals(
            listOf(
                FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("child", 1L)),
                FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("dep", 8L)),
                FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 4L)),
            ),
            sync.calls
        )
    }

    @Test
    fun `the card's confirmed delete writes nothing when its mark went meanwhile, not even over a newer mark of the day`() {
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(mark.copy(id = 9L)))

        assertEquals(emptyList<SymptomMark>(), router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.CHILD, "child", DAY, 1L, setOf(1L)))
        sync.childrenSymptomMarks.value = emptyMap()
        assertEquals(emptyList<SymptomMark>(), router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.CHILD, "child", DAY, 1L, setOf(1L)))

        assertEquals("nothing deleted, nothing marked", emptyList<FakeSyncRoles.Call>(), sync.calls)
    }

    @Test
    fun `the card's confirmed delete takes the other marks of the day it was opened over, so the day is not left marked`() {
        val otherDay = mark.copy(id = 3L, date = "2026-05-05")
        val cameMeanwhile = mark.copy(id = 5L, notes = "köhib")
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(mark.copy(id = 2L), mark, otherDay, cameMeanwhile))
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 4L, date = DAY), SymptomMark(id = 6L, date = DAY))

        val child = router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.CHILD, "child", DAY, 1L, setOf(1L, 2L))
        val own = router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.OWN, null, DAY, 6L, setOf(4L, 6L))

        assertEquals("the confirmed mark first", listOf(1L, 2L), child.map { it.id })
        assertEquals(listOf(6L, 4L), own.map { it.id })
        assertEquals(
            "the mark that came meanwhile stays",
            listOf("child" to 1L, "child" to 2L, "me" to 6L, "me" to 4L),
            sync.calls.map { it.args[0] to it.args[1] }
        )
    }

    @Test
    fun `the card's confirmed delete leaves another person's mark of the same day alone`() {
        sync.linkedChildren.value = listOf(LinkedChild("child", "Mia", "🐱", 0), LinkedChild("sibling", "Uku", "🐶", 1))
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(mark), "sibling" to listOf(mark))
        sync.dependentSymptomMarks.value = mapOf("dep" to listOf(mark))
        sync.remoteOwnSymptomMarks.value = listOf(mark)

        router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.CHILD, "child", DAY, 1L, setOf(1L))

        assertEquals(listOf(FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("child", 1L))), sync.calls)
    }

    @Test
    fun `a symptom-mark write reports whether it went out`() {
        assertTrue(router.onSymptomMarkToggled("", mark, null))
        assertTrue(router.onSymptomMarkToggled("me", null, 9L))
        assertFalse("nothing to write", router.onSymptomMarkToggled("", null, null))

        sync.currentUid.value = null
        assertFalse("signed out", router.onSymptomMarkToggled("", mark, null))

        sync.currentUid.value = "me"
        profile.save(profile.get().copy(isInactive = true))
        assertFalse("closed account", router.onSymptomMarkToggled("", mark, null))
        assertEquals(2, sync.calls.size)
    }

    @Test
    fun `a saved diary entry goes out with the catalogue records of its symptoms`() = runBlocking {
        val sneeze = catalog.insertSymptom(SymptomRecord(nameEt = "Aevastamine", icon = "🤧"))
        catalog.insertSymptom(SymptomRecord(nameEt = "Köha", icon = "😷"))
        val entry = DiaryEntry(id = 7L, date = DAY)
        val symptoms = listOf(DiarySymptom(7L, sneeze, 3))

        router.uploadSavedDiaryEntry(entry, symptoms, emptyList(), "child")

        val call = sync.calls.single()
        assertEquals("uploadDiaryEntryFull", call.name)
        assertEquals(listOf("child", entry, symptoms, emptyList<Any>()), call.args.take(4))
        assertEquals(listOf("Aevastamine"), (call.args[4] as List<*>).map { (it as SymptomRecord).nameEt })
    }

    @Test
    fun `a taken fact this device recorded is stamped as taken by the signed-in user`() {
        router.uploadOwnTakenFact(log.copy(takenByUid = "stale"), "child")

        assertEquals(FakeSyncRoles.Call("uploadMedicationTakenLog", listOf("child", log.copy(takenByUid = "me"))), sync.calls.single())
    }

    @Test
    fun `the course's one fact is written again even when the person's synced facts hold it`() {
        val fact = log.copy(id = medicationTakenFactId(3L, DAY))
        sync.remoteOwnMedicationTakenLogs.value = listOf(fact)
        sync.childrenMedicationTakenLogs.value = mapOf("child" to listOf(fact))
        sync.dependentMedicationTakenLogs.value = mapOf("dep" to listOf(fact))
        settle(null to false, "child" to false, "dep" to true)

        router.uploadTakenFactOnce(log, null)
        router.uploadTakenFactOnce(log, "child")
        router.uploadTakenFactOnce(log, "dep")

        assertEquals(listOf("me", "child", "dep"), sync.calls.map { it.args[0] })
    }

    @Test
    fun `an older-id fact of the course and day stops the write once the person's listener has settled`() {
        sync.childrenMedicationTakenLogs.value = mapOf("child" to listOf(log.copy(id = 41L)))

        router.uploadTakenFactOnce(log, "child")
        assertEquals("not settled: written", 1, sync.calls.size)

        settle("child" to false)
        sync.calls.clear()
        router.uploadTakenFactOnce(log, "child")
        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)

        router.uploadTakenFactOnce(log.copy(date = "2026-05-05"), "child")
        router.uploadTakenFactOnce(log.copy(medicationEntryId = 4L), "child")
        router.uploadTakenFactOnce(log, "dep")
        assertEquals("another day, course and person are written", 3, sync.calls.size)
    }

    @Test
    fun `an older-id fact whose delete is queued does not stop the write`() {
        sync.childrenMedicationTakenLogs.value = mapOf("child" to listOf(log.copy(id = 41L)))
        settle("child" to false)
        sync.currentUid.value = null
        router.deleteMedicationTakenLogRemote(41L, "child")
        sync.currentUid.value = "me"

        router.uploadTakenFactOnce(log, "child")

        assertEquals(listOf(FakeSyncRoles.Call("uploadMedicationTakenLog", listOf("child", log.copy(takenByUid = "me")))), sync.calls)
    }

    @Test
    fun `an unmark made while the mark waits on the queue goes out after the mark`() {
        val gate = CompletableDeferred<Unit>()
        val gated = object : IPendingCleanupRepository by queue {
            override suspend fun getPendingRemoteCleanups(): List<PendingRemoteCleanup> = gate.await().let { queue.getPendingRemoteCleanups() }
        }
        val gatedRouter = remoteWriteRouter(
            sync,
            profile,
            personCache,
            catalog,
            currentStationId = { 23 },
            remoteDeletes = remoteCleanupFlusher(sync, profile, gated, scope = virtualTimeAppScope(scheduler), clock = { DELETED_AT }).remoteDeletes,
        )
        val factId = medicationTakenFactId(3L, DAY)
        sync.childrenMedicationTakenLogs.value = mapOf("child" to listOf(log.copy(id = 41L)))
        settle("child" to false)
        sync.currentUid.value = null
        gatedRouter.deleteMedicationTakenLogRemote(41L, "child")
        sync.currentUid.value = "me"

        gatedRouter.uploadTakenFactOnce(log, "child")
        gatedRouter.deleteMedicationTakenLogRemote(factId, "child")
        assertEquals("both wait on the held read", emptyList<FakeSyncRoles.Call>(), sync.calls)
        gate.complete(Unit)
        scheduler.runCurrent()

        assertEquals(
            listOf(
                FakeSyncRoles.Call("uploadMedicationTakenLog", listOf("child", log.copy(takenByUid = "me"))),
                FakeSyncRoles.Call("deleteMedicationTakenLogRemoteAwait", listOf("child", factId)),
            ),
            sync.calls
        )
    }

    @Test
    fun `the taken-log listener key is the sync layer's`() {
        val collection = "medicationTakenLogs"
        assertEquals("${SyncTarget.Self.logLabel()}:$collection", takenLogsListenerKey(null, isDependent = false))
        assertEquals("${SyncTarget.Child("u").logLabel()}:$collection", takenLogsListenerKey("u", isDependent = false))
        assertEquals("${SyncTarget.Dependent("d").logLabel()}:$collection", takenLogsListenerKey("d", isDependent = true))
    }

    private fun settle(vararg persons: Pair<String?, Boolean>) {
        sync.settledListenerKeys.value = persons.mapTo(HashSet()) { (person, isDependent) -> takenLogsListenerKey(person, isDependent) }
    }

    @Test
    fun `a delete that cannot go out now stays queued as a tombstone for its person`() {
        sync.currentUid.value = null

        router.deleteDiaryEntryRemote(2L, null)
        router.onSymptomMarkToggled("dep", null, 9L)
        router.deleteMedicationEntryRemote(3L, "child")

        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)
        assertEquals(
            listOf(
                PendingRemoteCleanup(id = 1, kind = PendingRemoteCleanup.KIND_DELETE_DIARY_ENTRY, loserId = 2L, survivorId = DELETED_AT),
                PendingRemoteCleanup(id = 2, kind = PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, loserId = 9L, survivorId = DELETED_AT, targetUid = "dep"),
                PendingRemoteCleanup(
                    id = 3,
                    kind = PendingRemoteCleanup.KIND_DELETE_MEDICATION_ENTRY,
                    loserId = 3L,
                    survivorId = DELETED_AT,
                    targetUid = "child"
                ),
            ),
            queue.cleanups
        )
    }

    @Test
    fun `a delete for a child the list does not confirm is queued and raises the rejection`() {
        personCache.savePersonType("gone", TYPE_CHILD)

        router.deleteDiaryEntryRemote(7L, "gone")

        assertEquals(listOf(FakeSyncRoles.Call("reportWriteRejected")), sync.calls)
        assertEquals(listOf("gone"), queue.cleanups.map { it.targetUid })
    }

    @Test
    fun `a delete sent at once leaves no tombstone`() {
        router.deleteMedicationTakenLogRemote(6L, "dep")
        router.deleteDependentSymptomMark("dep", 1L)

        assertEquals(
            listOf(
                FakeSyncRoles.Call("deleteMedicationTakenLogRemoteAwait", listOf("dep", 6L)),
                FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("dep", 1L)),
            ),
            sync.calls
        )
        assertTrue(queue.cleanups.isEmpty())
    }

    @Test
    fun `writing a record again drops the tombstone of its id, even signed out`() {
        sync.currentUid.value = null
        router.deleteDiaryEntryRemote(2L, null)
        router.deleteMedicationTakenLogRemote(medicationTakenFactId(3L, DAY), "dep")
        router.deleteMedicationEntryRemote(3L, null)

        router.uploadDiaryEntryFull(DiaryEntry(id = 2L, date = DAY), emptyList(), emptyList(), emptyList(), null)
        router.uploadMedicationTakenLog(log, "dep")

        assertEquals(listOf(PendingRemoteCleanup.KIND_DELETE_MEDICATION_ENTRY), queue.cleanups.map { it.kind })
    }

    @Test
    fun `a delete named by the own uid is the owner's tombstone`() {
        sync.awaitFailure = IllegalStateException("offline")

        router.onSymptomMarkToggled("me", null, 9L)

        assertEquals(listOf<String?>(null), queue.cleanups.map { it.targetUid })
    }

    @Test
    fun `a failed delete is retried after 30 s and then 60 s of the test's clock, never on a real timer`() {
        sync.awaitFailure = IllegalStateException("offline")
        router.onSymptomMarkToggled("me", null, 9L)
        val send = FakeSyncRoles.Call("deleteSymptomMarkRemoteAwait", listOf("me", 9L))
        assertEquals(listOf(send), sync.calls)

        advance(29_999.milliseconds)
        assertEquals(listOf(send), sync.calls)
        advance(1.milliseconds)
        assertEquals(listOf(send, send), sync.calls)
        assertEquals(1, appLog.count(SYNC_VIEW_MODEL_LOG_TAG) { it.startsWith("remote cleanup DELETE_SYMPTOM_MARK failed") })
        assertEquals(
            "the tombstone stays queued",
            listOf(PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK to null),
            queue.cleanups.map { it.kind to it.targetUid }
        )

        advance(59_999.milliseconds)
        assertEquals(listOf(send, send), sync.calls)
        advance(1.milliseconds)
        assertEquals(listOf(send, send, send), sync.calls)
        assertEquals(1, queue.cleanups.size)
    }

    private fun advance(time: Duration) {
        scheduler.advanceTimeBy(time)
        scheduler.runCurrent()
    }

    @Test
    fun `a delete for a person this device does not list yet waits for the flush`() {
        sync.dependents.value = emptyList()

        assertFalse(router.onSymptomMarkToggled("dep", null, 9L))

        assertEquals(emptyList<FakeSyncRoles.Call>(), sync.calls)
        assertEquals(listOf("dep"), queue.cleanups.map { it.targetUid })
    }

    @Test
    fun `an adopted course's tombstone is its remote id, and uploading the course drops it`() {
        sync.currentUid.value = null
        router.deleteMedicationEntryRemote(30L, null)

        router.uploadMedicationEntry(entry.copy(remoteId = 30L), null, record)

        assertTrue(queue.cleanups.isEmpty())
    }

    private companion object {
        const val DAY = "2026-05-04"
        const val DELETED_AT = 5L
        const val CREATED_AT = "2026-05-04T08:30:00Z"
    }
}
