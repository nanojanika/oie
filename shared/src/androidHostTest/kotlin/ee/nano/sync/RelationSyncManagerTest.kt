package ee.nano.sync

import ee.nano.domain.enum.UserRole
import ee.nano.testsupport.AppLogRule
import com.google.firebase.firestore.FieldValue
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeFirestore.Op
import ee.nano.testsupport.FakeFirestore.Write
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.SystemMessage
import ee.nano.domain.sync.GeneratedPairingCode

@OptIn(ExperimentalCoroutinesApi::class)
class RelationSyncManagerTest {

    @get:Rule
    val appLog = AppLogRule()

    private val fake = FakeFirestore()
    private val db = fake.db
    private val serverTimestamp = mockk<FieldValue>()
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val codePayload = mapOf("uid" to KID, "nickname" to "Mari", "avatar" to "🐻", "createdAt" to serverTimestamp)
    private lateinit var manager: RelationSyncManager
    private val errors = mutableListOf<String?>()

    @Before
    fun setup() {
        stubAndroidLog()
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns serverTimestamp
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻", role = UserRole.CHILD)
    }

    @After
    fun tearDown() {
        unmockkStatic(FieldValue::class)
        unstubAndroidLog()
    }

    private fun runManagerTest(body: suspend TestScope.() -> Unit) = runTest {
        manager = RelationSyncManager(this, profileStore) { nextCode ?: securePairingCode() }
        body()
    }

    @Test
    fun `a new pairing code replaces the previous one and is stored on the profile`() = runManagerTest {
        fixCode()
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻", pairingCode = "OLDCODE1")
        fake.seed("pairingCodes/OLDCODE1", mapOf("uid" to KID))
        fake.seed("users/$KID/profile/data", mapOf("nickname" to "Mari"))

        val code = manager.generatePairingCode(db, KID) { errors += it }

        assertEquals(CODE, code?.code)
        assertEquals(
            listOf(
                Write(Op.SET, "pairingCodes/$CODE", codePayload),
                Write(Op.UPDATE, "users/$KID/profile/data", mapOf("pairingCode" to CODE)),
                Write(Op.DELETE, "pairingCodes/OLDCODE1")
            ),
            fake.writes
        )
        verify { profileStore.setPairingCode(CODE) }
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `without a profile doc the pairing code is merged in with the whole profile`() = runManagerTest {
        fixCode()

        manager.generatePairingCode(db, KID) { errors += it }

        assertEquals(
            listOf(
                Write(Op.SET, "pairingCodes/$CODE", codePayload),
                Write(
                    Op.SET,
                    "users/$KID/profile/data",
                    mapOf("nickname" to "Mari", "avatar" to "🐻", "pairingCode" to CODE),
                    merge = true
                )
            ),
            fake.writes
        )
    }

    @Test
    fun `a refused profile update keeps the profile and its account flags and withdraws the code`() = runManagerTest {
        fixCode()
        val stored = mapOf("nickname" to "Mari", "avatar" to "🐻", "role" to UserRole.CHILD.key, "isInactive" to true, "pendingDeletion" to true)
        fake.seed("users/$KID/profile/data", stored)
        fake.fail("users/$KID/profile/data", FakeFirestore.permissionDenied(), on = FakeFirestore.On.UPDATE)

        assertNull(manager.generatePairingCode(db, KID) { errors += it })

        assertEquals(stored, fake.data("users/$KID/profile/data"))
        assertNull(fake.data("pairingCodes/$CODE"))
        assertEquals(1, errors.size)
        verify(exactly = 0) { profileStore.setPairingCode(any()) }
    }

    @Test
    fun `a failed profile write keeps the previous code working`() = runManagerTest {
        fixCode()
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻", pairingCode = "OLDCODE1")
        fake.seed("pairingCodes/OLDCODE1", mapOf("uid" to KID))
        fake.seed("users/$KID/profile/data", mapOf("nickname" to "Mari", "pairingCode" to "OLDCODE1"))
        fake.fail("users/$KID/profile/data", RuntimeException("offline"), on = FakeFirestore.On.UPDATE)

        assertNull(manager.generatePairingCode(db, KID) { errors += it })

        assertEquals(mapOf("uid" to KID), fake.data("pairingCodes/OLDCODE1"))
        assertNull(fake.data("pairingCodes/$CODE"))
        assertEquals(listOf("sync.error.code_generate_failed"), errors)
    }

    @Test
    fun `a failed pairing code write reports the error and keeps the stored code`() = runManagerTest {
        fixCode()
        fake.fail("pairingCodes/$CODE")

        assertNull(manager.generatePairingCode(db, KID) { errors += it })

        assertEquals(listOf("sync.error.code_generate_failed"), errors)
        assertTrue(fake.writes.isEmpty())
        verify(exactly = 0) { profileStore.setPairingCode(any()) }
    }

    @Test
    fun `a random pairing code is eight characters from the unambiguous alphabet`() = runManagerTest {
        val code = manager.generatePairingCode(db, KID) { errors += it }!!.code

        assertTrue(code, code.matches(Regex("[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{8}")))
        assertEquals("pairingCodes/$code", fake.writes.first().path)
    }

    @Test
    fun `previewing a code upper-cases it and reads the child from the code doc`() = runManagerTest {
        fake.seed("pairingCodes/ABCD1234", mapOf("uid" to KID, "nickname" to "Mari", "avatar" to "🐻"))

        val preview = manager.previewChildByCode(db, PARENT, "abcd1234", emptyList()) { errors += it }

        assertEquals(ChildLinkPreview("ABCD1234", KID, "Mari", "🐻", isAlreadyLinked = false), preview)
        assertEquals(listOf<String?>(null), errors)
        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `a child is already linked by its link doc or by the local list`() = runManagerTest {
        fake.seed("pairingCodes/ABCD1234", mapOf("uid" to KID))

        val unlinked = manager.previewChildByCode(db, PARENT, "ABCD1234", emptyList()) {}!!
        val byList = manager.previewChildByCode(db, PARENT, "ABCD1234", listOf(LinkedChild(KID, "Mari", "🐻", 0))) {}!!
        fake.seed("users/$PARENT/linkedChildren/$KID")
        val byDoc = manager.previewChildByCode(db, PARENT, "ABCD1234", emptyList()) {}!!

        assertFalse(unlinked.isAlreadyLinked)
        assertTrue(byList.isAlreadyLinked)
        assertTrue(byDoc.isAlreadyLinked)
        assertEquals("" to "🦊", unlinked.nickname to unlinked.avatar)
    }

    @Test
    fun `an unknown, broken, own or unreadable code gives no preview and says why`() = runManagerTest {
        fake.seed("pairingCodes/NOUID000", mapOf("nickname" to "Mari"))
        fake.seed("pairingCodes/SELF0000", mapOf("uid" to PARENT))
        fake.seed("pairingCodes/FAIL0000", mapOf("uid" to KID))
        fake.fail("pairingCodes/FAIL0000")

        listOf("MISSING0", "NOUID000", "SELF0000", "FAIL0000").forEach { code ->
            assertNull(manager.previewChildByCode(db, PARENT, code, emptyList()) { errors += it })
        }

        assertEquals(
            listOf(
                "sync.error.code_not_found",
                "sync.error.code_invalid",
                "sync.error.code_self",
                "sync.error.code_check_failed"
            ),
            errors
        )
    }

    @Test
    fun `a code the rules refuse to read has expired and says so`() = runManagerTest {
        fake.seed("pairingCodes/OLDCODE1", mapOf("uid" to KID))
        fake.fail("pairingCodes/OLDCODE1", FakeFirestore.permissionDenied())

        assertNull(manager.previewChildByCode(db, PARENT, "OLDCODE1", emptyList()) { errors += it })

        assertEquals(listOf<String?>("sync.error.code_expired"), errors)
    }

    @Test
    fun `a refused read without a user, or a refused link-doc read, is a failed check`() = runManagerTest {
        fake.seed("pairingCodes/OLDCODE1", mapOf("uid" to KID))
        fake.fail("pairingCodes/OLDCODE1", FakeFirestore.permissionDenied())
        fake.seed("pairingCodes/ABCD1234", mapOf("uid" to KID))
        fake.fail("users/$PARENT/linkedChildren/$KID", FakeFirestore.permissionDenied())

        assertNull(manager.previewChildByCode(db, "", "OLDCODE1", emptyList()) { errors += it })
        assertNull(manager.previewChildByCode(db, PARENT, "ABCD1234", emptyList()) { errors += it })

        assertEquals(listOf<String?>("sync.error.code_check_failed", "sync.error.code_check_failed"), errors)
    }

    @Test
    fun `the code's age counts from the create commit, not from the profile write after it`() = runTest {
        val clock = ArrayDeque(listOf(1_000L, 4_000L))
        manager = RelationSyncManager(this, profileStore, nowMs = { clock.removeFirst() }) { CODE }

        val generated = manager.generatePairingCode(db, KID) { errors += it }

        assertEquals(GeneratedPairingCode(CODE, 3_000L), generated)
    }

    @Test
    fun `an expired code is withdrawn and forgotten`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻", pairingCode = "OLDCODE1")
        fake.seed("pairingCodes/OLDCODE1", mapOf("uid" to KID))

        manager.withdrawPairingCode(db, "OLDCODE1")
        advanceUntilIdle()

        assertNull(fake.data("pairingCodes/OLDCODE1"))
        verify { profileStore.setPairingCode(null) }
    }

    @Test
    fun `a refused link takes back only a new link doc and says why`() = runManagerTest {
        val fresh = ChildLinkPreview("ABCD1234", KID, "Mari", "🐻", isAlreadyLinked = false)
        fake.seed("users/$PARENT/linkedChildren/$KID")
        manager.undoHalfLink(db, PARENT, fresh, FakeFirestore.permissionDenied()) { errors += it }
        assertNull(fake.data("users/$PARENT/linkedChildren/$KID"))

        fake.seed("users/$PARENT/linkedChildren/$KID")
        manager.undoHalfLink(db, PARENT, fresh.copy(isAlreadyLinked = true), FakeFirestore.firestoreError("UNAVAILABLE")) { errors += it }
        assertTrue(fake.data("users/$PARENT/linkedChildren/$KID") != null)

        assertEquals(listOf<String?>("sync.error.code_expired", "sync.error.link_failed"), errors)
    }

    @Test
    fun `approving a role change promotes the child and unlinks every parent in one batch`() = runManagerTest {
        fake.seed("users/$KID/profile/data", mapOf("role" to UserRole.CHILD.key))
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari"))
        fake.seed("users/$KID/linkedParents/$PARENT")
        fake.seed("users/$KID/linkedParents/$OTHER_PARENT")

        manager.approveRoleChange(db, PARENT, KID)
        advanceUntilIdle()

        assertBatch(
            listOf(
                Write(Op.UPDATE, "users/$KID/profile/data", mapOf("role" to "parent"), batched = true),
                Write(Op.DELETE, "roleChangeRequests/$KID", batched = true),
                Write(Op.DELETE, "users/$PARENT/linkedChildren/$KID", batched = true),
                Write(Op.DELETE, "users/$KID/linkedParents/$PARENT", batched = true),
                Write(Op.DELETE, "users/$KID/linkedParents/$OTHER_PARENT", batched = true),
                Write(Op.DELETE, "users/$OTHER_PARENT/linkedChildren/$KID", batched = true),
                Write(Op.DELETE, "users/$PARENT/messages/role_request_$KID", batched = true),
                Write(Op.DELETE, "users/$OTHER_PARENT/messages/role_request_$KID", batched = true)
            ),
            fake.writes
        )
    }

    private fun seedOpenRoleRequest() {
        fake.seed("users/$KID/profile/data", mapOf("role" to UserRole.CHILD.key))
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari"))
        fake.seed("users/$KID/linkedParents/$PARENT")
    }

    @Test
    fun `a confirmed decision is done, an already decided one is skipped`() = runManagerTest {
        seedOpenRoleRequest()

        assertEquals(CommandOutcome.DONE, manager.approveRoleChange(db, PARENT, KID))
        assertEquals(CommandOutcome.SKIPPED, manager.approveRoleChange(db, PARENT, KID))
        assertEquals(CommandOutcome.SKIPPED, manager.denyRoleChange(db, PARENT, KID))
    }

    @Test
    fun `a refused decision is failed and writes nothing`() = runManagerTest {
        seedOpenRoleRequest()
        fake.fail("users/$KID/profile/data", FakeFirestore.permissionDenied(), on = FakeFirestore.On.UPDATE)

        assertEquals(CommandOutcome.FAILED, manager.approveRoleChange(db, PARENT, KID))
        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `a decision the server does not answer is reported queued after the timeout, not awaited for ever`() = runManagerTest {
        seedOpenRoleRequest()
        fake.hang("users/$KID/profile/data", on = FakeFirestore.On.UPDATE)

        val started = currentTime
        assertEquals(CommandOutcome.QUEUED, manager.approveRoleChange(db, PARENT, KID))
        assertEquals(RelationSyncManager.WRITE_TIMEOUT.inWholeMilliseconds, currentTime - started)
    }

    @Test
    fun `offline, a request with several parents waits one timeout, not one per message`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻")
        seedChildWithParents()
        fake.hang("users/$KID/profile/data", on = FakeFirestore.On.UPDATE)
        fake.hang("users/$PARENT/messages/*")
        fake.hang("users/$OTHER_PARENT/messages/*")

        val started = currentTime
        assertEquals(CommandOutcome.QUEUED, manager.requestAccountDeletion(db, KID))
        assertEquals(RelationSyncManager.WRITE_TIMEOUT.inWholeMilliseconds, currentTime - started)
    }

    @Test
    fun `offline, each parent message is issued, delete then set, before a request returns`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻")
        seedChildWithParents()
        fake.hang("users/$KID/profile/data", on = FakeFirestore.On.UPDATE)
        fake.hang("roleChangeRequests/$KID", on = FakeFirestore.On.SET)
        fake.hang("users/$PARENT/messages/*")
        fake.hang("users/$OTHER_PARENT/messages/*")

        fun messageWrites(type: String) = fake.issued
            .filter { it.path.endsWith("/messages/${type}_$KID") && !it.batched }
            .map { it.op to it.path.substringBefore("/messages") }

        assertEquals(CommandOutcome.QUEUED, manager.requestAccountDeletion(db, KID))
        assertEquals(
            listOf(Op.DELETE to "users/$PARENT", Op.SET to "users/$PARENT", Op.DELETE to "users/$OTHER_PARENT", Op.SET to "users/$OTHER_PARENT"),
            messageWrites(RelationSyncManager.DELETE_REQUEST)
        )

        assertEquals(CommandOutcome.QUEUED, manager.requestRoleChange(db, KID))
        assertEquals(
            listOf(Op.DELETE to "users/$PARENT", Op.SET to "users/$PARENT", Op.DELETE to "users/$OTHER_PARENT", Op.SET to "users/$OTHER_PARENT"),
            messageWrites("role_request")
        )
        assertTrue("nothing lands while offline", fake.writes.none { "/messages/" in it.path })
    }

    @Test
    fun `a write started without waiting is issued at once when it calls the SDK before suspending, and dropped otherwise`() = runTest {
        val issued = mutableListOf<String>()
        val never = CompletableDeferred<Unit>()

        issueWithoutWaiting {
            issued += "first"
            never.await()
        }
        issueWithoutWaiting {
            issued += "second"
            never.await()
        }
        assertEquals("issued in call order, before the caller goes on", listOf("first", "second"), issued)

        issueWithoutWaiting {
            yield()
            issued += "late"
        }
        advanceUntilIdle()
        assertEquals(listOf("first", "second"), issued)
    }

    @Test
    fun `a write that fails before it suspends throws to the caller, one that fails later is not seen`() = runTest {
        val refused = IllegalArgumentException("not encodable")
        val thrown = runCatching { issueWithoutWaiting { throw refused } }.exceptionOrNull()
        assertEquals(refused, thrown)

        val later = CompletableDeferred<Unit>()
        issueWithoutWaiting { later.await() }
        later.completeExceptionally(IllegalStateException("refused by the server"))
        advanceUntilIdle()
    }

    @Test
    fun `a message the SDK refuses at once is logged by its caller and the other parent's still issued`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻")
        seedChildWithParents()
        fake.hang("users/$KID/profile/data", on = FakeFirestore.On.UPDATE)
        fake.fail("users/$PARENT/messages/*", FakeFirestore.permissionDenied())
        fake.hang("users/$OTHER_PARENT/messages/*")

        assertEquals(CommandOutcome.QUEUED, manager.requestAccountDeletion(db, KID))
        assertTrue(fake.issued.any { it.op == Op.SET && it.path == "users/$OTHER_PARENT/messages/${RelationSyncManager.DELETE_REQUEST}_$KID" })
        assertEquals(1, appLog.count("RelationSyncManager") { it.startsWith("Account deletion request message failed") })
    }

    @Test
    fun `a child's requests report their outcome too`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻")
        assertEquals(CommandOutcome.SKIPPED, manager.requestRoleChange(db, KID))

        seedChildWithParents()
        assertEquals(CommandOutcome.DONE, manager.requestRoleChange(db, KID))

        fake.hang("users/$KID/profile/data", on = FakeFirestore.On.UPDATE)
        assertEquals(CommandOutcome.QUEUED, manager.requestAccountDeletion(db, KID))
    }

    @Test
    fun `a request that is already decided is neither approved nor denied again`() = runManagerTest {
        seedChildWithParents()

        manager.approveRoleChange(db, PARENT, KID)
        manager.denyRoleChange(db, PARENT, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
        assertEquals(1, appLog.count("RelationSyncManager", "Approve role change skipped: request already decided"))
        assertEquals(1, appLog.count("RelationSyncManager", "Deny role change skipped: request already decided"))
    }

    @Test
    fun `without a signed-in user nothing is requested, approved or denied`() = runManagerTest {
        seedChildWithParents()
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari"))

        manager.requestRoleChange(db, "")
        manager.approveRoleChange(db, "", KID)
        manager.denyRoleChange(db, "", KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `a failed role change approval writes nothing and keeps the request card`() = runManagerTest {
        val request = RoleChangeRequest(KID, "Mari", "🐻", 1L)
        manager.updateRoleChangeRequests { listOf(request) }
        fake.seed("users/$KID/profile/data")
        fake.fail("roleChangeRequests/$KID")

        manager.approveRoleChange(db, PARENT, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
        assertEquals(listOf(request), manager.roleChangeRequests.value)
        assertEquals(1, appLog.count("RelationSyncManager", "Approve role change failed: offline"))
    }

    @Test
    fun `denying a role change deletes the request, tells the child and withdraws every parent's message in one batch`() = runManagerTest {
        seedChildWithParents()
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari"))
        fake.seed("users/$PARENT/messages/role_request_$KID", roleRequestMessage())
        fake.seed("users/$OTHER_PARENT/messages/role_request_$KID", roleRequestMessage())

        manager.denyRoleChange(db, PARENT, KID)
        advanceUntilIdle()

        assertBatch(
            listOf(
                Write(Op.DELETE, "roleChangeRequests/$KID", batched = true),
                Write(Op.SET, "users/$KID/messages/$AUTO_ID", mapOf("type" to "role_denied", "timestamp" to serverTimestamp), batched = true),
                Write(Op.DELETE, "users/$PARENT/messages/role_request_$KID", batched = true),
                Write(Op.DELETE, "users/$OTHER_PARENT/messages/role_request_$KID", batched = true)
            ),
            fake.writes
        )
        assertNull(fake.data("users/$OTHER_PARENT/messages/role_request_$KID"))
    }

    @Test
    fun `a failed denial writes nothing, so the request and the child's state stay`() = runManagerTest {
        seedChildWithParents()
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari"))
        fake.fail("users/$KID/messages/*", FakeFirestore.permissionDenied())

        manager.denyRoleChange(db, PARENT, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
        assertEquals(1, appLog.count("RelationSyncManager") { it.startsWith("Deny role change failed") })
    }

    @Test
    fun `a denial whose co-parents cannot be read still denies and withdraws the own message`() = runManagerTest {
        seedChildWithParents()
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari"))
        fake.fail("users/$KID/linkedParents")

        manager.denyRoleChange(db, PARENT, KID)
        advanceUntilIdle()

        assertBatch(
            listOf(
                Write(Op.DELETE, "roleChangeRequests/$KID", batched = true),
                Write(Op.SET, "users/$KID/messages/$AUTO_ID", mapOf("type" to "role_denied", "timestamp" to serverTimestamp), batched = true),
                Write(Op.DELETE, "users/$PARENT/messages/role_request_$KID", batched = true)
            ),
            fake.writes
        )
    }

    @Test
    fun `a request files the document, then clears and rewrites each parent's role_request message`() = runManagerTest {
        seedChildWithParents()

        manager.requestRoleChange(db, KID)
        advanceUntilIdle()

        val request = mapOf("nickname" to "Mari", "avatar" to "🐻", "timestamp" to serverTimestamp)
        assertEquals(
            listOf(
                Write(Op.SET, "roleChangeRequests/$KID", request),
                Write(Op.DELETE, "users/$PARENT/messages/role_request_$KID"),
                Write(Op.SET, "users/$PARENT/messages/role_request_$KID", roleRequestMessage()),
                Write(Op.DELETE, "users/$OTHER_PARENT/messages/role_request_$KID"),
                Write(Op.SET, "users/$OTHER_PARENT/messages/role_request_$KID", roleRequestMessage())
            ),
            fake.writes
        )
        assertFalse(manager.roleChangePending.value)
    }

    @Test
    fun `a request whose linked parents cannot be read writes nothing`() = runManagerTest {
        seedChildWithParents()
        fake.fail("users/$KID/linkedParents")

        manager.requestRoleChange(db, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
        assertEquals(1, appLog.count("RelationSyncManager", "Role change request failed: offline"))
    }

    @Test
    fun `without a linked parent nothing is written and nothing is pending`() = runManagerTest {
        fake.seed("users/$KID/profile/data")

        manager.requestRoleChange(db, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
        assertFalse(manager.roleChangePending.value)
        assertEquals(1, appLog.count("RelationSyncManager", "Role change request skipped: no linked parent"))
    }

    @Test
    fun `a request that is still open is left untouched and its messages sent again`() = runManagerTest {
        seedChildWithParents()
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari", "timestamp" to 5L))

        manager.requestRoleChange(db, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.none { it.path == "roleChangeRequests/$KID" })
        assertEquals(mapOf<String, Any?>("nickname" to "Mari", "timestamp" to 5L), fake.data("roleChangeRequests/$KID"))
        assertEquals(roleRequestMessage(), fake.data("users/$PARENT/messages/role_request_$KID"))
        assertEquals(roleRequestMessage(), fake.data("users/$OTHER_PARENT/messages/role_request_$KID"))
    }

    @Test
    fun `after a denial the child can request again`() = runManagerTest {
        seedChildWithParents()
        manager.requestRoleChange(db, KID)
        advanceUntilIdle()
        manager.denyRoleChange(db, PARENT, KID)
        advanceUntilIdle()
        assertNull(fake.data("roleChangeRequests/$KID"))
        assertNull(fake.data("users/$OTHER_PARENT/messages/role_request_$KID"))

        manager.requestRoleChange(db, KID)
        advanceUntilIdle()

        assertEquals("Mari", fake.data("roleChangeRequests/$KID")?.get("nickname"))
        assertEquals(roleRequestMessage(), fake.data("users/$OTHER_PARENT/messages/role_request_$KID"))
    }

    @Test
    fun `a refused message keeps the request and the other parent's message`() = runManagerTest {
        seedChildWithParents()
        fake.fail("users/$OTHER_PARENT/messages/role_request_$KID", on = FakeFirestore.On.SET)

        manager.requestRoleChange(db, KID)
        advanceUntilIdle()

        assertEquals("Mari", fake.data("roleChangeRequests/$KID")?.get("nickname"))
        assertEquals(roleRequestMessage(), fake.data("users/$PARENT/messages/role_request_$KID"))
        assertNull(fake.data("users/$OTHER_PARENT/messages/role_request_$KID"))
        assertEquals(1, appLog.count("RelationSyncManager", "Role change request message failed: offline"))
    }

    @Test
    fun `a refused request sends no messages`() = runManagerTest {
        seedChildWithParents()
        fake.fail("roleChangeRequests/$KID", FakeFirestore.permissionDenied(), on = FakeFirestore.On.SET)

        manager.requestRoleChange(db, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
        assertFalse(manager.roleChangePending.value)
    }

    @Test
    fun `pending follows the own request document`() = runManagerTest {
        manager.onOwnRoleChangeRequest(exists = true)
        assertTrue(manager.roleChangePending.value)
        manager.onOwnRoleChangeRequest(exists = false)
        assertFalse(manager.roleChangePending.value)
    }

    @Test
    fun `a pending request is withdrawn once the server confirms no linked parent is left`() = runManagerTest {
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari"))
        manager.onOwnRoleChangeRequest(exists = true)

        manager.withdrawOrphanedRoleChangeRequest(db, KID)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.DELETE, "roleChangeRequests/$KID")), fake.writes)
    }

    @Test
    fun `a request with a linked parent, or nothing pending, is not withdrawn`() = runManagerTest {
        seedChildWithParents()
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari"))

        manager.withdrawOrphanedRoleChangeRequest(db, KID)
        advanceUntilIdle()
        manager.onOwnRoleChangeRequest(exists = true)
        manager.withdrawOrphanedRoleChangeRequest(db, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `a waiting account deletion request is withdrawn with its flag once the server confirms no linked parent is left`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻", role = UserRole.CHILD, pendingDeletion = true)
        fake.seed("users/$KID/profile/data", mapOf("pendingDeletion" to true))
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))

        manager.withdrawOrphanedAccountDeletionRequest(db, KID)
        advanceUntilIdle()

        assertBatch(
            listOf(
                Write(Op.UPDATE, "users/$KID/profile/data", mapOf("pendingDeletion" to false), batched = true),
                Write(Op.DELETE, "accountDeletionRequests/$KID", batched = true)
            ),
            fake.writes
        )
        assertEquals(1, appLog.count("RelationSyncManager", "Orphaned account deletion request withdrawn"))
    }

    @Test
    fun `an account deletion request with a linked parent, without a request document or without the waiting flag is not withdrawn`() = runManagerTest {
        seedChildWithParents()
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))

        manager.withdrawOrphanedAccountDeletionRequest(db, KID)
        advanceUntilIdle()
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻", role = UserRole.CHILD, pendingDeletion = true)
        manager.withdrawOrphanedAccountDeletionRequest(db, KID)
        advanceUntilIdle()
        fake.seed("users/$OTHER_KID/profile/data", mapOf("pendingDeletion" to true))
        manager.withdrawOrphanedAccountDeletionRequest(db, OTHER_KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `a failed withdrawal of an orphaned account deletion request keeps the request and is logged`() = runManagerTest {
        every { profileStore.get() } returns UserProfile(nickname = "Mari", avatar = "🐻", role = UserRole.CHILD, pendingDeletion = true)
        fake.seed("users/$KID/profile/data", mapOf("pendingDeletion" to true))
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))
        fake.fail("accountDeletionRequests/$KID", FakeFirestore.permissionDenied(), on = FakeFirestore.On.DELETE)

        manager.withdrawOrphanedAccountDeletionRequest(db, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
        assertEquals(1, appLog.count("RelationSyncManager") { it.startsWith("Withdrawing orphaned account deletion request failed") })
    }

    @Test
    fun `an account deletion request flags the profile and files the request, then clears and rewrites each parent's message`() = runManagerTest {
        seedChildWithParents()

        manager.requestAccountDeletion(db, KID)
        advanceUntilIdle()

        assertEquals(
            listOf(
                Write(Op.UPDATE, "users/$KID/profile/data", mapOf("pendingDeletion" to true), batched = true),
                Write(
                    Op.SET,
                    "accountDeletionRequests/$KID",
                    mapOf("nickname" to "Mari", "avatar" to "🐻", "timestamp" to serverTimestamp),
                    batched = true
                ),
                Write(Op.DELETE, "users/$PARENT/messages/delete_request_$KID"),
                Write(Op.SET, "users/$PARENT/messages/delete_request_$KID", deleteRequestMessage()),
                Write(Op.DELETE, "users/$OTHER_PARENT/messages/delete_request_$KID"),
                Write(Op.SET, "users/$OTHER_PARENT/messages/delete_request_$KID", deleteRequestMessage())
            ),
            fake.writes
        )
    }

    @Test
    fun `a refused parent message keeps the account deletion request and the other parent's message`() = runManagerTest {
        seedChildWithParents()
        fake.fail("users/$OTHER_PARENT/messages/*", FakeFirestore.permissionDenied(), on = FakeFirestore.On.SET)

        manager.requestAccountDeletion(db, KID)
        advanceUntilIdle()

        assertEquals("Mari", fake.data("accountDeletionRequests/$KID")?.get("nickname"))
        assertEquals(mapOf<String, Any?>("pendingDeletion" to true), fake.data("users/$KID/profile/data"))
        assertEquals(deleteRequestMessage(), fake.data("users/$PARENT/messages/delete_request_$KID"))
        assertNull(fake.data("users/$OTHER_PARENT/messages/delete_request_$KID"))
        assertEquals(1, appLog.count("RelationSyncManager", "Account deletion request message failed: PERMISSION_DENIED"))
    }

    @Test
    fun `an open account deletion request is left untouched and its messages sent again`() = runManagerTest {
        seedChildWithParents()
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari", "timestamp" to 5L))
        fake.seed("users/$PARENT/messages/delete_request_$KID", mapOf("type" to "delete_request"))

        manager.requestAccountDeletion(db, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.none { it.path == "accountDeletionRequests/$KID" })
        assertEquals(mapOf<String, Any?>("nickname" to "Mari", "timestamp" to 5L), fake.data("accountDeletionRequests/$KID"))
        assertEquals(deleteRequestMessage(), fake.data("users/$PARENT/messages/delete_request_$KID"))
        assertEquals(deleteRequestMessage(), fake.data("users/$OTHER_PARENT/messages/delete_request_$KID"))
    }

    @Test
    fun `a refused account deletion request sends no messages`() = runManagerTest {
        seedChildWithParents()
        fake.fail("accountDeletionRequests/$KID", FakeFirestore.permissionDenied(), on = FakeFirestore.On.SET)

        manager.requestAccountDeletion(db, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
        assertEquals(1, appLog.count("RelationSyncManager", "Account deletion request failed: PERMISSION_DENIED"))
    }

    @Test
    fun `approving an account deletion deactivates the child everywhere, messages child and co-parent and withdraws the request messages`() = runManagerTest {
        seedChildWithParents()
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))
        fake.seed("users/$PARENT/linkedChildren/$KID")
        fake.seed("users/$OTHER_PARENT/linkedChildren/$KID")

        manager.approveAccountDeletion(db, PARENT, KID, childNickname = null)
        advanceUntilIdle()

        assertEquals(Write(Op.DELETE, "users/$OTHER_PARENT/messages/child_deletion_approved_$KID"), fake.writes.first())
        assertBatch(
            listOf(
                Write(Op.UPDATE, "users/$KID/profile/data", mapOf("isInactive" to true, "pendingDeletion" to true), batched = true),
                Write(Op.UPDATE, "users/$PARENT/linkedChildren/$KID", mapOf("isInactive" to true), batched = true),
                Write(Op.UPDATE, "users/$OTHER_PARENT/linkedChildren/$KID", mapOf("isInactive" to true), batched = true),
                Write(Op.DELETE, "accountDeletionRequests/$KID", batched = true),
                Write(
                    Op.SET,
                    "users/$KID/messages/$AUTO_ID",
                    mapOf("type" to "delete_approved", "timestamp" to serverTimestamp),
                    batched = true
                ),
                Write(
                    Op.SET,
                    "users/$OTHER_PARENT/messages/child_deletion_approved_$KID",
                    mapOf(
                        "type" to "child_deletion_approved", "childUid" to KID,
                        "timestamp" to serverTimestamp
                    ),
                    batched = true
                ),
                Write(Op.DELETE, "users/$PARENT/messages/delete_request_$KID", batched = true),
                Write(Op.DELETE, "users/$OTHER_PARENT/messages/delete_request_$KID", batched = true)
            ),
            fake.writes.drop(1)
        )
    }

    @Test
    fun `an account deletion approval marks only the parents still linked`() = runManagerTest {
        val request = AccountDeletionRequest(KID, "Mari", "🐻", 1L)
        manager.updateAccountDeletionRequests { listOf(request) }
        fake.seed("users/$KID/profile/data")
        fake.seed("users/$KID/linkedParents/$PARENT")
        fake.seed("users/$PARENT/linkedChildren/$KID")
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))

        manager.approveAccountDeletion(db, PARENT, KID, "Mari")
        advanceUntilIdle()

        assertNull(fake.data("accountDeletionRequests/$KID"))
        assertEquals(mapOf<String, Any?>("isInactive" to true), fake.data("users/$PARENT/linkedChildren/$KID"))
        assertTrue(fake.writes.none { it.path.startsWith("users/$OTHER_PARENT/") })
    }

    @Test
    fun `an account deletion approval skips a half-unlinked parent the child still lists`() = runManagerTest {
        seedChildWithParents()
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))
        fake.seed("users/$PARENT/linkedChildren/$KID")

        manager.approveAccountDeletion(db, PARENT, KID, "Mari")
        advanceUntilIdle()

        assertNull(fake.data("accountDeletionRequests/$KID"))
        assertEquals(mapOf<String, Any?>("isInactive" to true), fake.data("users/$PARENT/linkedChildren/$KID"))
        assertNull(fake.data("users/$OTHER_PARENT/linkedChildren/$KID"))
        assertEquals(
            listOf(Write(Op.DELETE, "users/$OTHER_PARENT/messages/delete_request_$KID", batched = true)),
            fake.writes.filter { it.path.startsWith("users/$OTHER_PARENT/") }
        )
    }

    @Test
    fun `a role change approval goes through for a half-unlinked parent the child still lists`() = runManagerTest {
        fake.seed("users/$KID/profile/data", mapOf("role" to UserRole.CHILD.key))
        fake.seed("roleChangeRequests/$KID", mapOf("nickname" to "Mari"))
        fake.seed("users/$KID/linkedParents/$PARENT")
        fake.seed("users/$KID/linkedParents/$OTHER_PARENT")
        fake.seed("users/$PARENT/linkedChildren/$KID")

        manager.approveRoleChange(db, PARENT, KID)
        advanceUntilIdle()

        assertEquals("parent", fake.data("users/$KID/profile/data")?.get("role"))
        assertNull(fake.data("users/$KID/linkedParents/$OTHER_PARENT"))
        assertNull(fake.data("roleChangeRequests/$KID"))
    }

    @Test
    fun `an account deletion that is already decided is neither approved nor denied again`() = runManagerTest {
        seedChildWithParents()
        fake.seed("users/$KID/profile/data", mapOf("isInactive" to true, "pendingDeletion" to true))

        manager.approveAccountDeletion(db, PARENT, KID, "Mari")
        manager.denyAccountDeletion(db, PARENT, KID)
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
        assertEquals(mapOf<String, Any?>("isInactive" to true, "pendingDeletion" to true), fake.data("users/$KID/profile/data"))
        assertEquals(1, appLog.count("RelationSyncManager", "Approve account deletion skipped: request already decided"))
        assertEquals(1, appLog.count("RelationSyncManager", "Deny account deletion skipped: request already decided"))
    }

    @Test
    fun `a failed account deletion approval writes nothing and keeps the request`() = runManagerTest {
        seedChildWithParents()
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))
        fake.seed("users/$PARENT/linkedChildren/$KID")
        fake.seed("users/$OTHER_PARENT/linkedChildren/$KID")
        fake.fail("users/$OTHER_PARENT/messages/child_deletion_approved_$KID", FakeFirestore.permissionDenied(), on = FakeFirestore.On.SET)

        manager.approveAccountDeletion(db, PARENT, KID, "Mari")
        advanceUntilIdle()

        assertTrue(fake.writes.none { it.batched })
        assertEquals("Mari", fake.data("accountDeletionRequests/$KID")?.get("nickname"))
        assertEquals(1, appLog.count("RelationSyncManager", "Approve account deletion failed: PERMISSION_DENIED"))
    }

    @Test
    fun `without a signed-in user no account deletion is requested, approved or denied`() = runManagerTest {
        seedChildWithParents()
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))

        manager.requestAccountDeletion(db, "")
        manager.approveAccountDeletion(db, "", KID, "Mari")
        manager.denyAccountDeletion(db, PARENT, "")
        advanceUntilIdle()

        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `denying an account deletion clears the flag, deletes the request and withdraws every parent's message in one batch`() = runManagerTest {
        seedChildWithParents()
        fake.seed("users/$KID/profile/data", mapOf("pendingDeletion" to true))
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))

        manager.denyAccountDeletion(db, PARENT, KID)
        advanceUntilIdle()

        assertBatch(
            listOf(
                Write(Op.UPDATE, "users/$KID/profile/data", mapOf("pendingDeletion" to false), batched = true),
                Write(Op.DELETE, "accountDeletionRequests/$KID", batched = true),
                Write(Op.DELETE, "users/$PARENT/messages/delete_request_$KID", batched = true),
                Write(Op.DELETE, "users/$OTHER_PARENT/messages/delete_request_$KID", batched = true)
            ),
            fake.writes
        )
    }

    @Test
    fun `an account deletion denial whose co-parents cannot be read still denies and withdraws the own message`() = runManagerTest {
        fake.seed("users/$KID/profile/data", mapOf("pendingDeletion" to true))
        fake.seed("accountDeletionRequests/$KID", mapOf("nickname" to "Mari"))
        fake.fail("users/$KID/linkedParents")

        manager.denyAccountDeletion(db, PARENT, KID)
        advanceUntilIdle()

        assertBatch(
            listOf(
                Write(Op.UPDATE, "users/$KID/profile/data", mapOf("pendingDeletion" to false), batched = true),
                Write(Op.DELETE, "accountDeletionRequests/$KID", batched = true),
                Write(Op.DELETE, "users/$PARENT/messages/delete_request_$KID", batched = true)
            ),
            fake.writes
        )
    }

    @Test
    fun `deleting a message removes it from the user's messages`() = runManagerTest {
        manager.deleteMessage(db, KID, "m1")
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.DELETE, "users/$KID/messages/m1")), fake.writes)
    }

    @Test
    fun `clear empties every flow and the pending flag`() = runManagerTest {
        manager.updateRoleChangeRequests { listOf(RoleChangeRequest(KID, "Mari", "🐻", 1L)) }
        manager.updateAccountDeletionRequests { listOf(AccountDeletionRequest(KID, "Mari", "🐻", 1L)) }
        manager.setSystemMessages(listOf(SystemMessage("m1", "delete_approved")))
        manager.onOwnRoleChangeRequest(exists = true)

        manager.clear()

        assertTrue(manager.roleChangeRequests.value.isEmpty())
        assertTrue(manager.accountDeletionRequests.value.isEmpty())
        assertTrue(manager.systemMessages.value.isEmpty())
        assertFalse(manager.roleChangePending.value)
    }

    private var nextCode: String? = null

    private fun fixCode() {
        nextCode = CODE
    }

    private fun assertBatch(expected: List<Write>, actual: List<Write>) {
        val unmatched = actual.toMutableList()
        expected.forEach { e ->
            val pattern = Regex(e.path.split(AUTO_ID).joinToString("[^/]+") { Regex.escape(it) })
            val hit = unmatched.firstOrNull { it.copy(path = e.path) == e && pattern.matches(it.path) }
            assertTrue("missing $e in $actual", hit != null)
            unmatched.remove(hit)
        }
        assertTrue("unexpected $unmatched", unmatched.isEmpty())
    }

    private fun seedChildWithParents() {
        fake.seed("users/$KID/profile/data")
        fake.seed("users/$KID/linkedParents/$PARENT")
        fake.seed("users/$KID/linkedParents/$OTHER_PARENT")
    }

    private fun roleRequestMessage() = mapOf(
        "type" to "role_request", "childUid" to KID, "childNickname" to "Mari", "timestamp" to serverTimestamp
    )

    private fun deleteRequestMessage() = mapOf(
        "type" to "delete_request", "childUid" to KID, "childNickname" to "Mari", "timestamp" to serverTimestamp
    )

    private companion object {
        const val KID = "kid"
        const val OTHER_KID = "kid2"
        const val PARENT = "parent"
        const val OTHER_PARENT = "parent2"
        const val CODE = "ABCDEFGH"
        const val AUTO_ID = "{auto-id}"
    }
}
