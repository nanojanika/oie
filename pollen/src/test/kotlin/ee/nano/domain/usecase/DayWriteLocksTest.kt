package ee.nano.domain.usecase

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DayWriteLocksTest {

    private val locks = DayWriteLocks()

    @Test
    fun `a day's writes run one at a time, other days and people do not wait, and an idle lock is dropped`() = runTest {
        val order = mutableListOf<String>()
        val release = CompletableDeferred<Unit>()

        launch { locks.withDayLock(DAY, null) { order += "first"; release.await(); order += "first done" } }
        runCurrent()
        launch { locks.withDayLock(DAY, null) { order += "second" } }
        launch { locks.withDayLock(OTHER_DAY, null) { order += "other day" } }
        launch { locks.withDayLock(DAY, "child") { order += "child" } }
        runCurrent()

        assertEquals(listOf("first", "other day", "child"), order)
        assertEquals("the held day and its waiter", 1, locks.heldDays)

        release.complete(Unit)
        runCurrent()

        assertEquals(listOf("first", "other day", "child", "first done", "second"), order)
        assertEquals(0, locks.heldDays)
    }

    @Test
    fun `a writer cancelled while waiting leaves the lock to the others and is not counted`() = runTest {
        val release = CompletableDeferred<Unit>()
        launch { locks.withDayLock(DAY, null) { release.await() } }
        runCurrent()
        val waiting = launch { locks.withDayLock(DAY, null) { error("never runs") } }
        runCurrent()

        waiting.cancel()
        runCurrent()
        release.complete(Unit)
        runCurrent()

        assertEquals(0, locks.heldDays)
        assertEquals("next", locks.withDayLock(DAY, null) { "next" })
    }

    @Test
    fun `a failing block releases the lock`() = runTest {
        runCatching { locks.withDayLock(DAY, null) { error("boom") } }

        assertEquals("next", locks.withDayLock(DAY, null) { "next" })
        assertEquals(0, locks.heldDays)
    }

    private companion object {
        const val DAY = "2026-05-04"
        const val OTHER_DAY = "2026-05-05"
    }
}
