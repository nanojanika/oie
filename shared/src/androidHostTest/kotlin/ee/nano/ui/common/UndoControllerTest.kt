package ee.nano.ui.common

import androidx.compose.ui.platform.AccessibilityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class UndoControllerTest {

    @Test
    fun `request makes a request pending with its message and label`() = runTest {
        val controller = UndoController(backgroundScope)

        controller.request("Asukoht muudetud: Tartu", "Võta tagasi") { }

        val pending = controller.pending.value
        assertNotNull(pending)
        assertEquals("Asukoht muudetud: Tartu", pending?.message)
        assertEquals("Võta tagasi", pending?.actionLabel)
    }

    @Test
    fun `there is nothing pending before the first request`() = runTest {
        assertNull(UndoController(backgroundScope).pending.value)
    }

    @Test
    fun `a second request replaces the first without undoing it`() = runTest {
        val controller = UndoController(backgroundScope)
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
        val controller = UndoController(backgroundScope)

        controller.request("a", "Undo") { }
        val first = controller.pending.value!!.id
        controller.request("b", "Undo") { }
        val second = controller.pending.value!!.id

        assertEquals(true, second > first)
    }

    @Test
    fun `undo invokes the restore once and clears the pending request`() = runTest {
        val controller = UndoController(backgroundScope)
        var undoCount = 0

        controller.request("first", "Undo") { undoCount++ }
        controller.undo()

        assertEquals(1, undoCount)
        assertNull(controller.pending.value)
    }

    @Test
    fun `undo with nothing pending does nothing`() = runTest {
        val controller = UndoController(backgroundScope)

        controller.undo()

        assertNull(controller.pending.value)
    }

    @Test
    fun `dismissing the current request clears it without undoing`() = runTest {
        val controller = UndoController(backgroundScope)
        var undone = false

        controller.request("first", "Undo") { undone = true }
        controller.dismiss(controller.pending.value!!.id)

        assertNull(controller.pending.value)
        assertEquals(false, undone)
    }

    @Test
    fun `a stale dismiss leaves a newer pending request alone`() = runTest {
        val controller = UndoController(backgroundScope)

        controller.request("first", "Undo") { }
        val staleId = controller.pending.value!!.id
        controller.request("second", "Undo") { }

        controller.dismiss(staleId)

        assertEquals("second", controller.pending.value?.message)
    }

    @Test
    fun `undo is not repeatable`() = runTest {
        val controller = UndoController(backgroundScope)
        var undoCount = 0

        controller.request("first", "Undo") { undoCount++ }
        controller.undo()
        controller.undo()

        assertEquals(1, undoCount)
    }

    @Test
    fun `a restore whose context has changed is dropped rather than applied`() = runTest {
        val controller = UndoController(backgroundScope)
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
    fun `a restore whose context is unchanged is applied`() = runTest {
        val controller = UndoController(backgroundScope)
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

    @Test
    fun `an offer times out on its own and the change stands`() = runTest {
        val controller = UndoController(backgroundScope)
        var undone = false

        controller.request("first", "Undo") { undone = true }
        advanceTimeBy(UNDO_TIMEOUT - 1.milliseconds)
        runCurrent()
        assertNotNull("Still up just before the timeout.", controller.pending.value)

        advanceTimeBy(2.milliseconds)
        runCurrent()
        assertNull(controller.pending.value)
        assertFalse(undone)
    }

    @Test
    fun `a replacing request restarts the timeout`() = runTest {
        val controller = UndoController(backgroundScope)

        controller.request("first", "Undo") { }
        advanceTimeBy(3.seconds)
        runCurrent()
        controller.request("second", "Undo") { }
        advanceTimeBy(3.seconds)
        runCurrent()
        assertEquals("second", controller.pending.value?.message)

        advanceTimeBy(1_001.milliseconds)
        runCurrent()
        assertNull(controller.pending.value)
    }

    @Test
    fun `an offer raised after an undo gets its full timeout`() = runTest {
        val controller = UndoController(backgroundScope)

        controller.request("first", "Undo") { }
        advanceTimeBy(3.seconds)
        runCurrent()
        controller.undo()
        controller.request("second", "Undo") { }
        advanceTimeBy(3_999.milliseconds)
        runCurrent()
        assertEquals("second", controller.pending.value?.message)

        advanceTimeBy(2.milliseconds)
        runCurrent()
        assertNull(controller.pending.value)
    }

    @Test
    fun `replace undo and dismiss leave no stale timer running`() = runTest {
        val controller = UndoController(backgroundScope)
        fun runningTimers() = backgroundScope.coroutineContext[Job]!!.children.count { it.isActive }

        controller.request("first", "Undo") { }
        controller.request("second", "Undo") { }
        assertEquals(1, runningTimers())

        controller.undo()
        assertEquals(0, runningTimers())

        controller.request("third", "Undo") { }
        controller.dismiss(controller.pending.value!!.id)
        assertEquals(0, runningTimers())
    }

    @Test
    fun `a controller on a cancelled scope still takes requests`() = runTest {
        val controller = UndoController(CoroutineScope(Job().apply { cancel() }))

        controller.request("first", "Undo") { }
        advanceTimeBy(UNDO_TIMEOUT + 1.milliseconds)
        runCurrent()

        assertEquals("first", controller.pending.value?.message)
    }

    @Test
    fun `each request uses the timeout supplied at request time`() = runTest {
        var timeout = 20.seconds
        val controller = UndoController(backgroundScope) { timeout }

        controller.request("stretched", "Undo") { }
        advanceTimeBy(UNDO_TIMEOUT + 1.milliseconds)
        runCurrent()
        assertEquals("stretched", controller.pending.value?.message)
        advanceTimeBy(20.seconds - UNDO_TIMEOUT)
        runCurrent()
        assertNull(controller.pending.value)

        timeout = UNDO_TIMEOUT
        controller.request("flat", "Undo") { }
        advanceTimeBy(UNDO_TIMEOUT + 1.milliseconds)
        runCurrent()
        assertNull(controller.pending.value)
    }

    @Test
    fun `the undo timeout is stretched by the accessibility manager within its bounds`() {
        var asked: List<Any>? = null
        fun manager(result: Long) = object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean
            ): Long {
                asked = listOf(originalTimeoutMillis, containsIcons, containsText, containsControls)
                return result
            }
        }

        assertEquals(30.seconds, undoTimeout(manager(30_000L)))
        assertEquals(listOf<Any>(UNDO_TIMEOUT.inWholeMilliseconds, false, true, true), asked)
        assertEquals(UNDO_TIMEOUT, undoTimeout(manager(1_000L)))
        assertEquals(UNDO_MAX_TIMEOUT, undoTimeout(manager(Long.MAX_VALUE)))
        assertEquals(UNDO_TIMEOUT, undoTimeout(null))
    }

    @Test
    fun `a screen reader keeps the undo bar for the screen reader time, and the manager can still give more`() {
        fun manager(result: Long) = object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean
            ): Long = result
        }

        assertEquals(SCREEN_READER_UNDO_TIMEOUT, undoTimeout(null, SCREEN_READER_UNDO_TIMEOUT))
        assertEquals(SCREEN_READER_UNDO_TIMEOUT, undoTimeout(manager(UNDO_TIMEOUT.inWholeMilliseconds), SCREEN_READER_UNDO_TIMEOUT))
        assertEquals(30.seconds, undoTimeout(manager(30_000L), SCREEN_READER_UNDO_TIMEOUT))
        assertEquals(UNDO_TIMEOUT, undoTimeout(manager(UNDO_TIMEOUT.inWholeMilliseconds), null))
        assertEquals(10.seconds, SCREEN_READER_UNDO_TIMEOUT)
    }

    @Test
    fun `each offer is announced once with its action, and a notice with its message`() = runTest {
        val spoken = mutableListOf<String>()
        val controller = UndoController(backgroundScope, spoken::add)

        controller.request("Päevamärge eemaldatud", "Võta tagasi") { }
        controller.request("Asukoht muudetud: Tartu", "Võta tagasi") { }
        controller.notify("Fail salvestatud")

        assertEquals(
            listOf("Päevamärge eemaldatud, Võta tagasi", "Asukoht muudetud: Tartu, Võta tagasi", "Fail salvestatud"),
            spoken
        )
    }

    @Test
    fun `nothing is announced when an offer times out or is dismissed`() = runTest {
        val spoken = mutableListOf<String>()
        val controller = UndoController(backgroundScope, spoken::add) { 1.seconds }

        controller.request("first", "Undo") { }
        advanceTimeBy(1_001.milliseconds)
        runCurrent()
        controller.request("second", "Undo") { }
        controller.dismiss(controller.pending.value!!.id)

        assertEquals(listOf("first, Undo", "second, Undo"), spoken)
    }

    @Test
    fun `an applied reported undo announces the restored message without showing anything`() = runTest {
        val spoken = mutableListOf<String>()
        val controller = UndoController(backgroundScope, spoken::add)
        controller.requestReported("Päevamärge eemaldatud", "Võta tagasi", UndoOutcomeMessages("Ei taastatud", "Päevamärge taastatud")) { report ->
            report(true)
        }

        controller.undo()

        assertEquals(listOf("Päevamärge eemaldatud, Võta tagasi", "Päevamärge taastatud"), spoken)
        assertNull(controller.pending.value)
    }

    @Test
    fun `a reported undo that writes nothing announces only the notice, never the restored message`() = runTest {
        val spoken = mutableListOf<String>()
        val controller = UndoController(backgroundScope, spoken::add)
        controller.requestReported("Päevamärge eemaldatud", "Võta tagasi", UndoOutcomeMessages("Ei taastatud", "Päevamärge taastatud")) { report ->
            report(false)
            report(true)
        }

        controller.undo()

        assertEquals(listOf("Päevamärge eemaldatud, Võta tagasi", "Ei taastatud"), spoken)
    }

    @Test
    fun `an applied reported undo without a restored message says nothing more`() = runTest {
        val spoken = mutableListOf<String>()
        val controller = UndoController(backgroundScope, spoken::add)
        controller.requestReported("m", "Undo", UndoOutcomeMessages("nothing restored")) { report -> report(true) }

        controller.undo()

        assertEquals(listOf("m, Undo"), spoken)
    }

    @Test
    fun `a reported undo that writes nothing replaces the offer with a notice`() = runTest {
        val controller = UndoController(backgroundScope)
        controller.requestReported("Asukoht muudetud: Tartu", "Võta tagasi", UndoOutcomeMessages("Ei saanud tagasi võtta")) { report ->
            report(false)
        }

        controller.undo()

        val notice = controller.pending.value
        assertEquals("Ei saanud tagasi võtta", notice?.message)
        assertNull("a notice has nothing to take back", notice?.actionLabel)
    }

    @Test
    fun `a reported undo that writes leaves nothing pending`() = runTest {
        val controller = UndoController(backgroundScope)
        var restored = false
        controller.requestReported("m", "Undo", UndoOutcomeMessages("nothing restored")) { report ->
            restored = true
            report(true)
        }

        controller.undo()

        assertTrue(restored)
        assertNull(controller.pending.value)
    }

    @Test
    fun `a notice times out like an offer and undo on it does nothing`() = runTest {
        val controller = UndoController(backgroundScope) { 1.seconds }
        controller.notify("nothing restored")
        controller.undo()
        assertNull(controller.pending.value)

        controller.notify("nothing restored")
        advanceTimeBy(1_001.milliseconds)
        runCurrent()
        assertNull(controller.pending.value)
    }

    @Test
    fun `a late nothing-restored report keeps a newer offer`() = runTest {
        val controller = UndoController(backgroundScope)
        var report: ((Boolean) -> Unit)? = null
        controller.requestReported("first", "Undo", UndoOutcomeMessages("nothing restored")) { report = it }
        controller.undo()

        controller.request("second", "Undo") { }
        report!!(false)

        assertEquals("second", controller.pending.value?.message)
    }

    @Test
    fun `only the first report of a restore counts`() = runTest {
        val controller = UndoController(backgroundScope)
        var report: ((Boolean) -> Unit)? = null
        controller.requestReported("first", "Undo", UndoOutcomeMessages("nothing restored")) { report = it }
        controller.undo()

        val reportRestore = checkNotNull(report)
        reportRestore(true)
        reportRestore(false)

        assertNull(controller.pending.value)
    }
}
