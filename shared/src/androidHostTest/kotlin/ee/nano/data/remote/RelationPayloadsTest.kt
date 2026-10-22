package ee.nano.data.remote

import com.google.firebase.firestore.DocumentSnapshot as NativeDocumentSnapshot
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.Timestamp
import dev.gitlive.firebase.firestore.invoke
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.CHILD_COLOR_COUNT
import ee.nano.domain.model.DEPENDENT_COLOR_COUNT
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.sync.toDependentPerson
import ee.nano.sync.toLinkedChild
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.absoluteValue

class RelationPayloadsTest {

    private fun snapshot(docId: String, wire: Map<String, Any?>): DocumentSnapshot {
        val fields = wire.mapValues { (_, v) -> if (v == FieldValue.serverTimestamp) firestoreTimestampOf(SERVER_NOW) else v }
            .mapValues { (_, v) -> if (v is Timestamp) com.google.firebase.Timestamp(v.seconds, v.nanoseconds) else v }
        val snap = mockk<NativeDocumentSnapshot>()
        every { snap.id } returns docId
        every { snap.get(any<String>()) } answers { fields[firstArg<String>()] }
        every { snap.get(any<String>(), any<NativeDocumentSnapshot.ServerTimestampBehavior>()) } answers { fields[firstArg<String>()] }
        return DocumentSnapshot.invoke(snap)
    }

    @Test
    fun `a linked child round-trips through its link doc, a missing nickname read as blank`() {
        val color = "kid".hashCode().absoluteValue % CHILD_COLOR_COUNT
        assertEquals(LinkedChild("kid", "Mari", "🐻", color), snapshot("kid", linkedChildToFirestore("Mari", "🐻")).toLinkedChild())
        assertEquals(LinkedChild("kid", "", "🐻", color), snapshot("kid", linkedChildToFirestore("", "🐻")).toLinkedChild())
        assertEquals(
            LinkedChild("kid", "Mari", "🦊", color, isInactive = true),
            snapshot("kid", mapOf("nickname" to "Mari", "isInactive" to true)).toLinkedChild()
        )
    }

    @Test
    fun `a dependent round-trips through its profile card`() {
        val color = "dep".hashCode().absoluteValue % DEPENDENT_COLOR_COUNT
        assertEquals(DependentPerson("dep", "Vanaema", "👵", color), snapshot("dep", profileCardToFirestore("Vanaema", "👵")).toDependentPerson())
        assertEquals(DependentPerson("dep", "", "👤", color), snapshot("dep", emptyMap()).toDependentPerson())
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
        assertEquals(
            mapOf("uid" to "kid", "nickname" to "Mari", "avatar" to "🐻", "createdAt" to FieldValue.serverTimestamp),
            pairingCodeToFirestore("kid", "Mari", "🐻")
        )
    }

    @Test
    fun `the message payloads keep today's wire shape, a null child nickname left out`() {
        val now = FieldValue.serverTimestamp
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
