package ee.nano.sync

import ee.nano.notification.ReminderRolling
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

class SystemNotificationRequestIdTest {

    @Test
    fun `a message without a tag is named by its id`() {
        assertEquals("system-1005", systemNotificationRequestId(1005, null))
    }

    @Test
    fun `two kinds for one child stay apart and one kind replaces itself`() {
        val deleteRequest = systemNotificationRequestId(1002, "child-1")

        assertNotEquals(deleteRequest, systemNotificationRequestId(1004, "child-1"))
        assertNotEquals(deleteRequest, systemNotificationRequestId(1002, "child-2"))
        assertEquals(deleteRequest, systemNotificationRequestId(1002, "child-1"))
    }

    @Test
    fun `a system notification is never taken for a reminder request`() {
        listOf(null, "child-1", "ee.nano.reminder.1").forEach { tag ->
            assertFalse(ReminderRolling.isReminderRequest(systemNotificationRequestId(1001, tag)), "tag $tag")
        }
    }
}
