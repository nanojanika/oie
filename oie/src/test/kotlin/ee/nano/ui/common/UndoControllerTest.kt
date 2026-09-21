package ee.nano.ui.common

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UndoControllerTest {

    @Test
    fun `request makes a request pending with its message and label`() = runTest {
        val controller = UndoController()

        controller.request("Asukoht muudetud: Tartu", "Võta tagasi") { }

        val pending = controller.pending.value
        assertNotNull(pending)
        assertEquals("Asukoht muudetud: Tartu", pending?.message)
        assertEquals("Võta tagasi", pending?.actionLabel)
    }

    @Test
    fun `there is nothing pending before the first request`() = runTest {
        assertNull(UndoController().pending.value)
    }

    @Test
    fun `a second request replaces the first without undoing it`() = runTest {
        val controller = UndoController()
        var firstUndone = false

        controller.request("first", "Undo") { firstUndone = true }
        val firstId = controller.pending.value!!.id
        controller.request("second", "Undo") { }

        val pending = controller.pending.value
        assertEquals("second", pending?.message)
        assertEquals(false, firstUndone)
        assertEquals(true, pending!!.id != firstId)
    }

    @Test
    fun `each request gets a distinct increasing id`() = runTest {
        val controller = UndoController()

        controller.request("a", "Undo") { }
        val first = controller.pending.value!!.id
        controller.request("b", "Undo") { }
        val second = controller.pending.value!!.id

        assertEquals(true, second > first)
    }

    @Test
    fun `undo invokes the restore once and clears the pending request`() = runTest {
        val controller = UndoController()
        var undoCount = 0

        controller.request("first", "Undo") { undoCount++ }
        controller.undo()

        assertEquals(1, undoCount)
        assertNull(controller.pending.value)
    }

    @Test
    fun `undo with nothing pending does nothing`() = runTest {
        val controller = UndoController()

        controller.undo()

        assertNull(controller.pending.value)
    }

    @Test
    fun `dismissing the current request clears it without undoing`() = runTest {
        val controller = UndoController()
        var undone = false

        controller.request("first", "Undo") { undone = true }
        controller.dismiss(controller.pending.value!!.id)

        assertNull(controller.pending.value)
        assertEquals(false, undone)
    }

    @Test
    fun `a stale dismiss leaves a newer pending request alone`() = runTest {
        val controller = UndoController()

        controller.request("first", "Undo") { }
        val staleId = controller.pending.value!!.id
        controller.request("second", "Undo") { }

        controller.dismiss(staleId)

        assertEquals("second", controller.pending.value?.message)
    }

    @Test
    fun `undo is not repeatable`() = runTest {
        val controller = UndoController()
        var undoCount = 0

        controller.request("first", "Undo") { undoCount++ }
        controller.undo()
        controller.undo()

        assertEquals(1, undoCount)
    }

    @Test
    fun `a restore whose context has changed is dropped rather than applied`() = runBlocking {
        val controller = UndoController()
        var activePerson: String? = null
        var restored = false

        val personAtRequest = activePerson
        controller.request(
            message = "Location changed to Tartu",
            actionLabel = "Undo",
            guard = { activePerson == personAtRequest }
        ) { restored = true }

        activePerson = "child-1"
        controller.undo()

        assertFalse("The restore must not run against a different person.", restored)
        assertNull("A stale offer must still be consumed.", controller.pending.value)
    }

    @Test
    fun `a restore whose context is unchanged is applied`() = runBlocking {
        val controller = UndoController()
        val activePerson: String? = "child-1"
        var restored = false

        val personAtRequest = activePerson
        controller.request(
            message = "Location changed to Tartu",
            actionLabel = "Undo",
            guard = { activePerson == personAtRequest }
        ) { restored = true }

        controller.undo()

        assertTrue(restored)
        assertNull(controller.pending.value)
    }
}
