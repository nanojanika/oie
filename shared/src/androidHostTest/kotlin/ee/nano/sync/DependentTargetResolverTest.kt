package ee.nano.sync

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class DependentTargetResolverTest {

    private val dependents = MutableStateFlow<List<DependentPerson>>(emptyList())
    private val confirmedFor = MutableStateFlow<String?>(null)
    private val children = MutableStateFlow<List<LinkedChild>>(emptyList())
    private val signedIn = MutableStateFlow<String?>(ME)
    private val resolver = DependentTargetResolver(dependents, confirmedFor, children, signedIn)

    private fun list(vararg ids: String) {
        dependents.value = ids.map { DependentPerson(it, "Mari", "👤", 0) }
    }

    @Test
    fun `the own uid, a listed dependent and a listed child are known without the server's list`() {
        list(DEP)
        children.value = listOf(LinkedChild(CHILD, "Kati", "🦊", 0))

        assertEquals(false, resolver.known(ME, ME))
        assertEquals(true, resolver.known(DEP, ME))
        assertEquals(false, resolver.known(CHILD, ME))
        assertNull(resolver.known(OTHER, ME))
    }

    @Test
    fun `an unlisted person is no dependent only once the server confirmed the signed-in parent's list`() {
        list()
        assertNull("a cached list may be stale", resolver.known(OTHER, ME))

        confirmedFor.value = "previous-uid"
        assertNull("another account's list says nothing", resolver.known(OTHER, ME))

        confirmedFor.value = ME
        assertEquals(false, resolver.known(OTHER, ME))
    }

    @Test
    fun `a write waits for the server's list`() = runTest {
        val answer = async { resolver.resolve(DEP, ME) }
        runCurrent()
        assertFalse(answer.isCompleted)

        list(DEP)
        confirmedFor.value = ME

        assertTrue(answer.await())
    }

    @Test
    fun `a write waiting for the list is answered by the person being listed`() = runTest {
        val answer = async { resolver.resolve(DEP, ME) }
        runCurrent()

        list(DEP)

        assertTrue(answer.await())
    }

    @Test
    fun `a write throws when the answer is still unknown after 3 s`() = runTest {
        val answer = async { runCatching { resolver.resolve(DEP, ME) } }
        advanceTimeBy(DependentTargetResolver.DEPENDENTS_WAIT - 1.milliseconds)
        runCurrent()
        assertFalse(answer.isCompleted)

        advanceTimeBy(2.milliseconds)

        assertTrue(answer.await().exceptionOrNull() is DependentTargetResolver.DependentsNotLoadedException)
    }

    @Test
    fun `a wait ends at once when another user signs in`() = runTest {
        val answer = async { runCatching { resolver.resolve(DEP, ME) } }
        runCurrent()

        signedIn.value = OTHER
        runCurrent()

        assertTrue(answer.isCompleted)
        assertTrue(answer.await().exceptionOrNull() is DependentTargetResolver.UserChangedException)
    }

    private companion object {
        const val ME = "parent-1"
        const val DEP = "dependent-1"
        const val CHILD = "child-1"
        const val OTHER = "someone-1"
    }
}
