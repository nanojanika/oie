package ee.nano.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class AccountDeletionReadinessTest {

    private val ownKeys = MARK_COLLECTIONS.map { "self:$it" }.toSet()
    private val loadedParents = AccountDeletionReadiness(
        signedIn = true,
        linkedParentsSettled = true,
        linkedParentsLoaded = true,
        hasLinkedParents = true
    )

    @Test
    fun `signed out nothing is waited for`() {
        assertEquals(OwnDataState.READY, AccountDeletionReadiness(signedIn = false).state)
    }

    @Test
    fun `the linked parents not settled yet is loading`() {
        assertEquals(OwnDataState.LOADING, AccountDeletionReadiness(signedIn = true).state)
    }

    @Test
    fun `the linked parents settled by failing is failed`() {
        assertEquals(OwnDataState.FAILED, AccountDeletionReadiness(signedIn = true, linkedParentsSettled = true).state)
    }

    @Test
    fun `without linked parents there is no own data to wait for`() {
        assertEquals(OwnDataState.READY, loadedParents.copy(hasLinkedParents = false).state)
    }

    @Test
    fun `with linked parents every own collection must have delivered`() {
        assertEquals(OwnDataState.LOADING, loadedParents.copy(settledListenerKeys = ownKeys - "self:diaryEntries").state)
        assertEquals(OwnDataState.READY, loadedParents.copy(settledListenerKeys = ownKeys).state)
    }

    @Test
    fun `one failed own collection is failed, even when the rest has delivered`() {
        val state = loadedParents.copy(settledListenerKeys = ownKeys, failedListenerKeys = setOf("self:symptomMarks")).state
        assertEquals(OwnDataState.FAILED, state)
    }

    @Test
    fun `another person's failed listener does not block the own deletion`() {
        val state = loadedParents.copy(settledListenerKeys = ownKeys, failedListenerKeys = setOf("child:kid:symptomMarks")).state
        assertEquals(OwnDataState.READY, state)
    }
}
