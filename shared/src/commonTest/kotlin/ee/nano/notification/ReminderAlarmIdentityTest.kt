package ee.nano.notification

import ee.nano.notification.ReminderAlarmIdentity.Purpose
import kotlin.test.Test
import kotlin.test.assertEquals

class ReminderAlarmIdentityTest {

    @Test
    fun `the identities are Android's for the owner and a person with edge ids and every purpose`() {
        assertEquals(-132625306, ReminderAlarmIdentity.id(null, 1, Purpose.ALARM))
        assertEquals(-738607730, ReminderAlarmIdentity.id(null, 1, Purpose.SNOOZE))
        assertEquals(-34123155, ReminderAlarmIdentity.id("kid-uid-1", 1774677600000L, Purpose.ALARM))
        assertEquals(173276244, ReminderAlarmIdentity.id("kid-uid-1", 1774677600000L, Purpose.SNOOZE))
        assertEquals(1569176676, ReminderAlarmIdentity.id("dep-7", -5, Purpose.NOTIFICATION))
        assertEquals(-1981234574, ReminderAlarmIdentity.id(null, Long.MAX_VALUE, Purpose.TAKEN_ACTION))
        assertEquals(-1618442191, ReminderAlarmIdentity.id("Õie", 3, Purpose.CONTENT_ACTION))
    }

    @Test
    fun `a blank person is the owner`() {
        assertEquals(423940338, ReminderAlarmIdentity.id("", 42, Purpose.ALARM))
        assertEquals(ReminderAlarmIdentity.id(null, 42, Purpose.ALARM), ReminderAlarmIdentity.id("", 42, Purpose.ALARM))
        assertEquals(1513361322, ReminderAlarmIdentity.id("  ", 3, Purpose.DISMISS_ACTION))
    }

    @Test
    fun `the purposes are Android's names in Android's order`() {
        assertEquals(
            listOf("ALARM", "SNOOZE", "NOTIFICATION", "TAKEN_ACTION", "DISMISS_ACTION", "CONTENT_ACTION"),
            Purpose.entries.map { it.name }
        )
    }
}
