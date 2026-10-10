package ee.nano.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.RoleChangeRequest
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class RelationPayloadsTest {

    private fun snapshot(docId: String, wire: Map<String, Any?>): DocumentSnapshot {
        val fields = wire.mapValues { (_, v) -> if (v == FieldValue.serverTimestamp()) firestoreTimestampOf(SERVER_NOW) else v }
        val snap = mockk<DocumentSnapshot>()
        every { snap.id } returns docId
        every { snap.getString(any()) } answers { fields[firstArg<String>()] as? String }
        every { snap.get(any<String>()) } answers { fields[firstArg<String>()] }
        return snap
    }

    @Test
    fun `a linked child round-trips through its link doc`() {
        assertEquals(LinkedChild("kid", "Mari", "🐻", 2), snapshot("kid", linkedChildToFirestore("Mari", "🐻")).toLinkedChild(2))
    }

    @Test
    fun `a dependent round-trips through its profile card`() {
        assertEquals(DependentPerson("dep", "Vanaema", "👵", 1), snapshot("dep", profileCardToFirestore("Vanaema", "👵")).toDependentPerson(1))
    }

    @Test
    fun `both request documents round-trip with the server's timestamp`() {
        val wire = relationRequestToFirestore("Mari", "🐻")

        assertEquals(RoleChangeRequest("kid", "Mari", "🐻", SERVER_NOW), snapshot("kid", wire).toRoleChangeRequest())
        assertEquals(AccountDeletionRequest("kid", "Mari", "🐻", SERVER_NOW), snapshot("kid", wire).toAccountDeletionRequest())
    }

    @Test
    fun `the profile and link payloads keep today's wire shape`() {
        assertEquals(mapOf("nickname" to "Mari", "avatar" to "🐻"), profileCardToFirestore("Mari", "🐻"))
        assertEquals(mapOf("nickname" to "Isa", "avatar" to "👨", "pairingCode" to "ABC123"), profileCardToFirestore("Isa", "👨", pairingCode = "ABC123"))
        assertEquals(mapOf("nickname" to "Mari", "avatar" to "🐻"), ownProfileToFirestore("Mari", "🐻", role = null))
        assertEquals(mapOf("nickname" to "Mari", "avatar" to "🐻", "role" to UserRole.PARENT.key), ownProfileToFirestore("Mari", "🐻", UserRole.PARENT))
        assertEquals(mapOf("uid" to "kid", "nickname" to "Mari", "avatar" to "🐻"), pairingCodeToFirestore("kid", "Mari", "🐻"))
    }

    @Test
    fun `the message payloads keep today's wire shape, a null child nickname left out`() {
        val now = FieldValue.serverTimestamp()
        assertEquals(mapOf("type" to "removal", "timestamp" to now), childMessageToFirestore("removal"))
        assertEquals(
            mapOf("type" to "role_request", "childUid" to "kid", "childNickname" to "", "timestamp" to now),
            parentMessageToFirestore("role_request", "kid", "")
        )
        assertEquals(
            mapOf("type" to "child_deletion_approved", "childUid" to "kid", "timestamp" to now),
            parentMessageToFirestore("child_deletion_approved", "kid", null)
        )
        assertEquals(mapOf("nickname" to "Mari", "avatar" to "🐻", "timestamp" to now), relationRequestToFirestore("Mari", "🐻"))
    }

    private companion object {
        const val SERVER_NOW = 1_760_000_000_000L
    }
}
