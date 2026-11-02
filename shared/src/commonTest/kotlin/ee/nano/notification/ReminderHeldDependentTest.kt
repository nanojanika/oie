package ee.nano.notification

import ee.nano.testsupport.AppLogRecorder
import ee.nano.testsupport.FakePersonCacheRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReminderHeldDependentTest {

    private val logs = AppLogRecorder()
    private val cache = FakePersonCacheRepository()

    @BeforeTest
    fun start() = logs.start()

    @AfterTest
    fun stop() = logs.stop()

    @Test
    fun `only a held dependent's reminder is dropped - logged when it says what`() {
        cache.holdRemovedDependent("held", 1L)

        assertFalse(heldAfterRemoval(cache, null, TAG, "Reminder 1"), "the owner is never held")
        assertFalse(heldAfterRemoval(cache, "listed", TAG, "Reminder 2"))
        assertTrue(heldAfterRemoval(cache, "held", TAG))
        assertEquals(0, logs.count(TAG) { true }, "a replan's check logs nothing")
        assertTrue(heldAfterRemoval(cache, "held", TAG, "Reminder 3"))
        assertEquals(1, logs.count(TAG) { it == "Reminder 3 dropped: its dependent is held after a removal" })

        cache.releaseRemovedDependent("held")
        assertFalse(heldAfterRemoval(cache, "held", TAG, "Reminder 4"))
    }

    private companion object {
        const val TAG = "HeldTest"
    }
}
