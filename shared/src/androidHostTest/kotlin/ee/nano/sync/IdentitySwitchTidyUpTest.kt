package ee.nano.sync

import android.app.Application
import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.FirebaseFirestore
import ee.nano.data.local.UserProfileStore
import ee.nano.data.repository.DayMarkRepositoryImpl
import ee.nano.data.repository.LocalDataWipeImpl
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.data.repository.MonotonicRowStamp
import ee.nano.data.repository.OutboxRepositoryImpl
import ee.nano.data.repository.contract.InMemoryDiaryDatabase
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_DEPENDENT
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeKeyValueStore
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@OptIn(ExperimentalCoroutinesApi::class)
class IdentitySwitchTidyUpTest {

    val database = InMemoryDiaryDatabase()

    @get:Rule
    val appLog = AppLogRule()

    private val store = UserProfileStore(FakeKeyValueStore())
    private val sync = FakeSyncRoles()
    private val reminders = FakeMedicationReminderScheduler()
    private var flushes = 0

    private val secondFlush = CompletableDeferred<Unit>()
    private val stamp = MonotonicRowStamp { 1_000L }
    private val dao get() = database.dao
    private val outbox by lazy { OutboxRepositoryImpl(dao) }
    private val dayMarks by lazy { DayMarkRepositoryImpl(dao, stamp) }
    private val medications by lazy { MedicationRepositoryImpl(dao, stamp) }

    @Before
    fun openDatabase() = database.open()

    @After
    fun cleanUp() {
        store.clearProfile()
        database.close()
    }

    private val adopted = mutableListOf<List<String>>()

    private var adoptAnswer: suspend (depId: String) -> Unit = {}

    private val adoption = DependentAdoption { parentUid, depId, nickname, avatar ->
        adopted += listOf(parentUid, depId, nickname, avatar)
        adoptAnswer(depId)
    }

    @get:Rule
    val tmp = TemporaryFolder()

    private val backup by lazy { DeletedMarksBackup(File(tmp.root, DeletedMarksBackup.DIR_NAME).path) }

    private val writtenBack = mutableListOf<Map<String, Map<String, Any?>>>()
    private var writeAnswer: suspend () -> Unit = {}
    private var outcome: (Map<String, Map<String, Any?>>) -> WriteBackOutcome = { WriteBackOutcome(it.size) }
    private val writer = MissingMarksWriter { _, docs ->
        writeAnswer()
        writtenBack += docs
        outcome(docs)
    }

    private fun tidyUp(wipe: ILocalDataWipe = LocalDataWipeImpl(dao), guard: AccountDeletionGuard = AccountDeletionGuard(deletedMarks = backup)) =
        IdentitySwitchTidyUp(
            sync,
            store,
            outbox,
            LocalPersonCopyRemoval(reminders, wipe),
            adoption,
            TidyUpQueues({
                if (++flushes == 2) secondFlush.complete(Unit)
                Job()
            }, guard, DeletedMarksWriteBack(guard.deletedMarks, guard, writer, store::dependentsToAdopt))
        )

    private suspend fun restoredPhoneSwitchedToB() {
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a"))
        dayMarks.insertSymptomMark(SymptomMark(id = 1, date = DAY, notes = "🤧", createdAt = 1))
        dayMarks.insertSymptomMark(SymptomMark(id = 2, date = DAY, notes = "🤧", createdAt = 1, targetUid = "dep"))
        dayMarks.insertSymptomMark(SymptomMark(id = 3, date = DAY, notes = "🤧", createdAt = 1, targetUid = "kid"))
        medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Kid's", isCustom = true, targetUid = "kid"))
        medications.insertMedicationEntryWithFreshId(
            MedicationEntry(id = 50, medicationId = 40, startDate = DAY, targetUid = "kid", reminderEnabled = true, remoteId = 55)
        )
        outbox.getPendingRows().forEach { outbox.markSynced(it) }
        dao.insertPendingRemoteCleanup(
            PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DELETE_SYMPTOM_MARK, loserId = 9, survivorId = 1, targetUid = "kid")
        )
        store.setKnownDependentIds("uid-a", setOf("dep"))
        store.setShownMessageIds("uid-a", setOf("m@1"))
        store.savePersonName("dep", "Vanaema")
        store.savePersonType("dep", TYPE_DEPENDENT)
        store.savePersonAvatar("dep", "👵")
        store.savePersonName("kid", "Mia")
        store.savePersonType("kid", TYPE_CHILD)
        store.setFirebaseUid("uid-b")
        sync.currentUid.value = "uid-b"
    }

    private suspend fun pending(): List<Pair<Long, String?>> =
        outbox.getPendingRows().map { it.id to (it as? OutboxRow.Symptom)?.mark?.targetUid }

    @Test
    fun `a switch re-queues the own and the dependent's rows, adopts the dependent, and drops the child with its alarms`() = runTest {
        restoredPhoneSwitchedToB()

        tidyUp().run("uid-b")

        assertEquals(listOf(1L to null, 2L to "dep"), pending())
        assertEquals(setOf("dep"), outbox.rowTargets())
        assertEquals("the child's custom record goes too", null, dao.getMedicationRecord(40))
        assertEquals(listOf(FakeMedicationReminderScheduler.Call.RemovePerson("kid")), reminders.calls)
        assertEquals(listOf(listOf("uid-b", "dep", "Vanaema", "👵")), adopted)
        assertNull(store.getPersonType("kid"))
        assertEquals(emptySet<String>(), store.getKnownDependentIds("uid-a"))
        assertEquals(emptySet<String>(), store.getShownMessageIds("uid-a"))
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())
        assertEquals(emptySet<String>(), store.dependentsToAdopt())
        assertEquals("after each phase", 2, flushes)
    }

    @Test
    fun `no switch, no tidy-up`() = runTest {
        store.save(UserProfile(nickname = "Mari"))
        dayMarks.insertSymptomMark(SymptomMark(id = 3, date = DAY, notes = "🤧", createdAt = 1, targetUid = "kid"))
        outbox.getPendingRows().forEach { outbox.markSynced(it) }
        store.setFirebaseUid("uid-a")
        store.setFirebaseUid("uid-a")

        tidyUp().run("uid-a")

        assertEquals(emptyList<Pair<Long, String?>>(), pending())
        assertEquals(setOf("kid"), outbox.rowTargets())
        assertEquals(0, flushes)
    }

    @Test
    fun `start runs once the signed-in uid is the stored one, and not on a first install`() = runTest {
        tidyUp().start(backgroundScope)
        sync.currentUid.value = "uid-a"
        store.setFirebaseUid("uid-a")
        runCurrent()
        assertEquals(0, flushes)

        restoredPhoneSwitchedToB()
        withContext(Dispatchers.Default) { withTimeout(10.seconds) { secondFlush.await() } }

        assertEquals(listOf(1L to null, 2L to "dep"), pending())
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())
    }

    private fun dependentDeletedByAnAccountDeletion() {
        store.save(UserProfile(nickname = "Mari", firebaseUid = "uid-a"))
        sync.currentUid.value = "uid-a"
        store.savePersonName("dep", "Vanaema")
        store.savePersonType("dep", TYPE_DEPENDENT)
        store.savePersonAvatar("dep", "👵")
        store.addDependentsToAdopt(setOf("dep"))
    }

    @Test
    fun `a failed account deletion's dependent is listed again once the guard is released, never while it runs`() = runTest {
        dependentDeletedByAnAccountDeletion()
        val guard = AccountDeletionGuard()
        val release = CompletableDeferred<Unit>()
        val deletion = launch {
            guard.runIfFree(false) {
                release.await()
                false
            }
        }
        runCurrent()
        tidyUp(guard = guard).start(backgroundScope)
        runCurrent()

        assertTrue("nothing is listed while the deletion runs", adopted.isEmpty())
        assertEquals(setOf("dep"), store.dependentsToAdopt())

        release.complete(Unit)
        deletion.join()
        runCurrent()

        assertEquals(listOf(listOf("uid-a", "dep", "Vanaema", "👵")), adopted)
        assertEquals(emptySet<String>(), store.dependentsToAdopt())
        assertEquals("its queued rows go once it is listed", 1, flushes)
    }

    @Test
    fun `the marks a failed deletion kept are written back after the adoption, only for the stored uid`() = runTest {
        dependentDeletedByAnAccountDeletion()
        val own = mapOf("marks/uid-a/symptomMarks/7" to mapOf<String, Any?>("icon" to "🤧"))
        val dependents = mapOf("marks/uid-a/dependents/dep/symptomMarks/8" to mapOf<String, Any?>("icon" to "🌼"))
        backup.save("uid-a", own)
        backup.save("uid-a", dependents)
        backup.save("uid-other", mapOf("marks/uid-other/symptomMarks/9" to mapOf<String, Any?>("icon" to "x")))
        writeAnswer = { assertEquals("listed first", 1, adopted.size) }

        tidyUp().run("uid-a")

        assertEquals(listOf(own, dependents), writtenBack)
        assertTrue("written back, then dropped; another account's dropped unwritten", backup.pending().isEmpty())
    }

    @Test
    fun `a write-back that fails stays kept for the next run, and none runs while a deletion holds the guard`() = runTest {
        dependentDeletedByAnAccountDeletion()
        val docs = mapOf("marks/uid-a/symptomMarks/7" to mapOf<String, Any?>("icon" to "🤧"))
        backup.save("uid-a", docs)
        writeAnswer = { throw IOException("offline") }

        tidyUp().run("uid-a")

        assertEquals(listOf(docs), backup.pending().map { it.second.docs })
        assertEquals(1, appLog.count("DeletedMarksWriteBack") { it.startsWith("Writing back the deleted records failed") })

        writeAnswer = {}
        val guard = AccountDeletionGuard(deletedMarks = backup)
        val release = CompletableDeferred<Unit>()
        val deletion = launch {
            guard.runIfFree(false) {
                release.await()
                false
            }
        }
        runCurrent()
        tidyUp(guard = guard).start(backgroundScope)
        runCurrent()
        assertTrue("nothing written while it runs", writtenBack.isEmpty())

        release.complete(Unit)
        deletion.join()
        runCurrent()
        assertEquals(listOf(docs), writtenBack)
        assertTrue(backup.pending().isEmpty())
    }

    @Test
    fun `a dependent's mark waits while the dependent waits for its listing, and goes when it was deleted since`() = runTest {
        dependentDeletedByAnAccountDeletion()
        val waiting = "marks/uid-a/dependents/dep/symptomMarks/8"
        val deletedSince = "marks/uid-a/dependents/gone/symptomMarks/9"
        val own = "marks/uid-a/symptomMarks/7"
        backup.save("uid-a", listOf(own, waiting, deletedSince).associateWith { emptyMap() })
        adoptAnswer = { throw IOException("offline") }
        outcome = { docs -> WriteBackOutcome(1, docs.keys - own) }

        tidyUp().run("uid-a")

        assertEquals(listOf(setOf(waiting)), backup.pending().map { it.second.docs.keys })
    }

    @Test
    fun `nothing is written back once the account's profile is gone, and the copy stays`() = runTest {
        dependentDeletedByAnAccountDeletion()
        backup.save("uid-a", mapOf("marks/uid-a/symptomMarks/7" to emptyMap()))
        outcome = { WriteBackOutcome(0, accountGone = true) }

        tidyUp().run("uid-a")

        assertEquals(1, backup.pending().size)
    }

    @Test
    fun `a deletion starting during a write-back waits for it before it reads`() = runTest {
        dependentDeletedByAnAccountDeletion()
        backup.save("uid-a", mapOf("marks/uid-a/symptomMarks/7" to emptyMap()))
        val guard = AccountDeletionGuard(deletedMarks = backup)
        val landed = CompletableDeferred<Unit>()
        writeAnswer = { landed.await() }
        val writing = launch { tidyUp(guard = guard).run("uid-a") }
        runCurrent()

        var readAfterWrite: Boolean? = null
        val deletion = launch {
            guard.runIfFree(false) {
                guard.awaitWritesBeforeReading {}
                readAfterWrite = landed.isCompleted
                false
            }
        }
        runCurrent()
        assertNull("still waiting for the write-back", readAfterWrite)
        landed.complete(Unit)
        writing.join()
        deletion.join()
        assertEquals(true, readAfterWrite)
    }

    @Test
    fun `an adoption a deletion overtakes writes nothing and stays recorded for the next release`() = runTest {
        dependentDeletedByAnAccountDeletion()
        val guard = AccountDeletionGuard()
        val release = CompletableDeferred<Unit>()
        val deletion = launch {
            guard.runIfFree(false) {
                release.await()
                false
            }
        }
        runCurrent()

        tidyUp(guard = guard).run("uid-a")

        assertTrue(adopted.isEmpty())
        assertEquals(setOf("dep"), store.dependentsToAdopt())
        release.complete(Unit)
        deletion.join()
    }

    @Test
    fun `a run cut off while dropping a child goes on at the next start and ends the same`() = runTest {
        restoredPhoneSwitchedToB()
        val real = LocalDataWipeImpl(dao)
        var attempts = 0
        val dying = object : ILocalDataWipe by real {
            override suspend fun deleteAllForTarget(targetUid: String) {
                attempts++
                throw IllegalStateException("process died")
            }
        }

        tidyUp(dying).run("uid-b")

        assertEquals("tried again at once a few times", 4, attempts)

        assertEquals("the switch stays recorded", setOf("uid-a"), store.pendingIdentitySwitches())
        assertEquals("the dependent was recorded first", setOf("dep"), store.dependentsToAdopt())
        assertTrue(adopted.isEmpty())

        tidyUp(real).run("uid-b")

        assertEquals(listOf(1L to null, 2L to "dep"), pending())
        assertEquals(setOf("dep"), outbox.rowTargets())
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())
        assertEquals(emptySet<String>(), store.dependentsToAdopt())
    }

    @Test
    fun `a local phase that fails once is tried again in the same run`() = runTest {
        restoredPhoneSwitchedToB()
        val real = LocalDataWipeImpl(dao)
        var failures = 1
        val flaky = object : ILocalDataWipe by real {
            override suspend fun deleteAllForTarget(targetUid: String) =
                if (failures-- > 0) throw IllegalStateException("database busy") else real.deleteAllForTarget(targetUid)
        }

        tidyUp(flaky).run("uid-b")

        assertEquals(setOf("dep"), outbox.rowTargets())
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())
        assertEquals(listOf("uid-b", "dep"), adopted.single().take(2))
    }

    @Test
    fun `a repeated run sends nothing new and adopts nothing twice`() = runTest {
        restoredPhoneSwitchedToB()
        tidyUp().run("uid-b")
        outbox.getPendingRows().forEach { outbox.markSynced(it) }

        tidyUp().run("uid-b")

        assertEquals(emptyList<Pair<Long, String?>>(), pending())
        assertEquals(1, adopted.size)
    }

    @Test
    fun `an adoption that fails offline stays recorded and is done at the next start`() = runTest {
        restoredPhoneSwitchedToB()
        adoptAnswer = { throw IOException("offline") }

        tidyUp().run("uid-b")

        assertEquals(setOf("dep"), store.dependentsToAdopt())
        assertEquals(emptySet<String>(), store.pendingIdentitySwitches())
        adoptAnswer = {}

        tidyUp().run("uid-b")

        assertEquals(emptySet<String>(), store.dependentsToAdopt())
        assertEquals(2, adopted.size)
    }

    @Test
    fun `a refused adoption stays recorded, one failure does not hold back the others, and a deleted dependent is not listed again`() = runTest {
        restoredPhoneSwitchedToB()
        store.savePersonName("dep-2", "Isa")
        store.addDependentsToAdopt(setOf("dep-2", "deleted"))
        adoptAnswer = { if (it == "dep") throw FakeFirestore.permissionDenied() }
        flushes = 0

        tidyUp().run("uid-b")

        assertEquals("a refusal is tried again at the next start", setOf("dep"), store.dependentsToAdopt())
        assertEquals(setOf("dep", "dep-2"), adopted.map { it[1] }.toSet())
        assertEquals("the local phase and the adoption that listed dep-2", 2, flushes)
    }

    @Test
    fun `an adoption stops when another uid is signed in`() = runTest {
        restoredPhoneSwitchedToB()
        adoptAnswer = { sync.currentUid.value = "uid-c" }
        store.addDependentsToAdopt(setOf("dep", "dep-2"))
        store.savePersonName("dep-2", "Isa")

        tidyUp().run("uid-b")

        assertEquals(1, adopted.size)
        assertEquals("the other one waits for its own uid's next run", 1, store.dependentsToAdopt().size)
    }

    @Test
    fun `dependents are the typed ones, or untyped but known before, and only with a cached name`() {
        val dependents = IdentitySwitchTidyUp.previousDependents(
            targets = setOf("typed-dep", "kid", "untyped-known", "deleted-leftover", "untyped-unknown"),
            knownBefore = setOf("untyped-known", "deleted-leftover", "known-no-rows", "known-forgotten"),
            personType = mapOf("typed-dep" to TYPE_DEPENDENT, "kid" to TYPE_CHILD)::get,
            personName = mapOf("typed-dep" to "Vanaema", "kid" to "Mia", "untyped-known" to "Onu", "known-no-rows" to "Isa")::get,
        )

        assertEquals(setOf("typed-dep", "untyped-known", "known-no-rows"), dependents)
    }

    @Test
    fun `a dependent still waiting from an earlier switch is not dropped by the next one`() = runTest {
        restoredPhoneSwitchedToB()
        adoptAnswer = { throw IOException("offline") }
        tidyUp().run("uid-b")
        assertEquals(setOf("dep"), store.dependentsToAdopt())
        store.savePersonType("dep", "")

        store.setFirebaseUid("uid-c")
        sync.currentUid.value = "uid-c"
        adoptAnswer = {}
        tidyUp().run("uid-c")

        assertEquals(setOf("dep"), outbox.rowTargets())
        assertEquals(listOf("uid-c", "dep"), adopted.last().take(2))
        assertEquals(emptySet<String>(), store.dependentsToAdopt())
    }

    @Test
    fun `an adopted dependent's synced rows are queued again and a child's queued cleanup goes`() = runTest {
        restoredPhoneSwitchedToB()

        tidyUp().run("uid-b")

        assertEquals(SyncState.PENDING, dao.getSymptomMarkById(2)!!.syncState)
        assertEquals(emptyList<PendingRemoteCleanup>(), dao.getPendingRemoteCleanups())
    }

    @Test
    fun `the firestore adoption merges the cached name and avatar into the dependent's own doc, keeping a deleting flag`() = runTest {
        val fake = FakeFirestore()
        fake.seed("users/uid-b/dependents/dep", mapOf("deleting" to true))
        val firebase = object : IFirebaseProvider {
            override val isAvailable = true
            override val auth: FirebaseAuth get() = error("not used")
            override val firestore: FirebaseFirestore = fake.db
        }

        FirestoreDependentAdoption(firebase).adopt("uid-b", "dep", "Vanaema", "👵")

        assertEquals(mapOf("deleting" to true, "nickname" to "Vanaema", "avatar" to "👵"), fake.data("users/uid-b/dependents/dep"))
        assertTrue(fake.writes.single().merge)
    }

    private companion object {
        const val DAY = "2026-06-15"
    }
}
