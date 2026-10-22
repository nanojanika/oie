package ee.nano.sync

import ee.nano.data.local.UserProfileStore
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.LocalRow
import ee.nano.testsupport.LocalTable
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DependentLocalCleanupTest {

    @get:Rule
    val appLog = AppLogRule()

    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val knownDependentIds = mutableMapOf<String, Set<String>>()
    private val fake = FakeFirestore()
    private val wipe = FakeLocalDataWipe()

    private val hookCalls = mutableListOf<String>()
    private val errors = mutableListOf<String>()
    private var dbReads = 0
    private var cancelReminders: suspend (String) -> Unit = {}
    private var deleteFailure: Exception? = null
    private val toListAgain = mutableSetOf<String>()

    private lateinit var manager: ProfileSyncManager
    private lateinit var cleanup: DependentLocalCleanup

    @Before
    fun setUp() {
        stubAndroidLog()
        every { profileStore.getKnownDependentIds(any()) } answers { knownDependentIds[firstArg()] ?: emptySet() }
        every { profileStore.setKnownDependentIds(any(), any()) } answers { knownDependentIds[firstArg()] = secondArg() }
        wipe.seed(listOf(LocalRow(LocalTable.DIARY_ENTRIES, DEP), LocalRow(LocalTable.DIARY_ENTRIES, "other")))
    }

    @After
    fun tearDown() = unstubAndroidLog()

    private fun runCleanupTest(body: suspend TestScope.() -> Unit) = runTest {
        manager = ProfileSyncManager(this, profileStore)
        val failingWipe = object : ee.nano.domain.repository.ILocalDataWipe by wipe {
            override suspend fun deleteAllForTarget(targetUid: String) {
                hookCalls += "wipe:$targetUid"
                deleteFailure?.let { throw it }
                wipe.deleteAllForTarget(targetUid)
            }
        }
        cleanup = DependentLocalCleanup(
            this, manager, failingWipe,
            DependentLocalCleanup.Hooks(
                removeListeners = { hookCalls += "removeListeners:$it" },
                cancelReminders = { hookCalls += "cancelReminders:$it"; cancelReminders(it) },
                forgetSyncedData = { hookCalls += "forgetSyncedData:$it" },
                db = { dbReads++; fake.db },
                setLastError = { errors += it },
                toListAgain = { it in toListAgain },
            ),
        )
        body()
    }

    @Test
    fun `a dependent removed elsewhere is cleaned up in order and then forgotten`() = runCleanupTest {
        knownDependentIds[PARENT] = setOf(DEP, "dep2")

        cleanup.onDependentRemovedRemotely(PARENT, DEP)
        runCurrent()

        assertEquals(
            listOf("removeListeners:$DEP", "cancelReminders:$DEP", "wipe:$DEP", "forgetSyncedData:$DEP"),
            hookCalls,
        )
        assertEquals(listOf(LocalRow(LocalTable.DIARY_ENTRIES, "other")), wipe.rows)
        assertEquals(setOf("dep2"), knownDependentIds[PARENT])
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `a dependent to be listed again after a failed account deletion keeps its local data and stays known`() = runCleanupTest {
        knownDependentIds[PARENT] = setOf(DEP)
        toListAgain += DEP

        cleanup.onDependentRemovedRemotely(PARENT, DEP)
        runCurrent()

        assertTrue(hookCalls.isEmpty())
        assertEquals(2, wipe.rows.size)
        assertEquals(setOf(DEP), knownDependentIds[PARENT])

        toListAgain.clear()
        cleanup.onDependentRemovedRemotely(PARENT, DEP)
        runCurrent()
        assertEquals("forgetSyncedData:$DEP", hookCalls.last())
    }

    @Test
    fun `a failed local wipe is reported, still drops the synced data and keeps the dependent known`() = runCleanupTest {
        knownDependentIds[PARENT] = setOf(DEP)
        deleteFailure = IllegalStateException("disk full")

        cleanup.onDependentRemovedRemotely(PARENT, DEP)
        runCurrent()

        assertEquals(listOf("sync.error.dependent_local_delete_failed"), errors)
        assertEquals("forgetSyncedData:$DEP", hookCalls.last())
        assertEquals(setOf(DEP), knownDependentIds[PARENT])
        assertEquals(1, appLog.count("SyncService") { it.startsWith("Dependent local cleanup failed") })
    }

    @Test
    fun `a failed cleanup after a deletion here puts the dependent back as known`() = runCleanupTest {
        deleteFailure = IllegalStateException("disk full")

        cleanup.cleanUpOrRememberRemoved(PARENT, DEP)

        assertEquals(setOf(DEP), knownDependentIds[PARENT])
        assertEquals(listOf("sync.error.dependent_local_delete_failed"), errors)
    }

    @Test
    fun `a cancelled cleanup is rethrown and not reported as a failure`() = runCleanupTest {
        knownDependentIds[PARENT] = setOf("dep2")
        cancelReminders = { throw CancellationException("left") }

        val thrown = runCatching { cleanup.cleanUpOrRememberRemoved(PARENT, DEP) }.exceptionOrNull()

        assertTrue(thrown is CancellationException)
        assertTrue(errors.isEmpty())
        assertEquals(listOf("removeListeners:$DEP", "cancelReminders:$DEP"), hookCalls)
        assertEquals(setOf("dep2"), knownDependentIds[PARENT])
    }

    @Test
    fun `a second removal of a dependent being cleaned up is ignored until the first ends`() = runCleanupTest {
        val gate = CompletableDeferred<Unit>()
        cancelReminders = { gate.await() }

        cleanup.onDependentRemovedRemotely(PARENT, DEP)
        runCurrent()
        cleanup.onDependentRemovedRemotely(PARENT, DEP)
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        cleanup.onDependentRemovedRemotely(PARENT, DEP)
        runCurrent()

        assertEquals(2, hookCalls.count { it == "removeListeners:$DEP" })
    }

    @Test
    fun `writes are skipped only for a dependent flagged as being deleted`() = runCleanupTest {
        fake.seed("users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaema", "deleting" to true))
        fake.seed("users/$PARENT/dependents/dep2", mapOf("nickname" to "Vanaisa"))
        manager.listenToDependents(fake.db, PARENT) { _, _ -> }
        fake.emit("users/$PARENT/dependents")

        assertTrue(cleanup.skipDeletingDependent(DEP))
        assertFalse(cleanup.skipDeletingDependent("dep2"))
        assertEquals(1, appLog.count("SyncService", "Write skipped: the dependent is being deleted"))
    }

    @Test
    fun `a flagged deletion is resumed once per signed-in session`() = runCleanupTest {
        fake.seed("users/$PARENT/dependents/$DEP", mapOf("nickname" to "Vanaema", "deleting" to true))

        cleanup.resumeDependentDeletion(PARENT, DEP)
        runCurrent()
        cleanup.resumeDependentDeletion(PARENT, DEP)
        runCurrent()

        assertEquals(1, dbReads)
        assertEquals(null, fake.data("users/$PARENT/dependents/$DEP"))
        assertEquals(listOf(LocalRow(LocalTable.DIARY_ENTRIES, "other")), wipe.rows)

        cleanup.onSignedIn()
        cleanup.resumeDependentDeletion(PARENT, DEP)
        runCurrent()

        assertEquals(2, dbReads)
        assertEquals(2, hookCalls.count { it == "removeListeners:$DEP" })
    }

    private companion object {
        const val PARENT = "parent"
        const val DEP = "dep"
    }
}
