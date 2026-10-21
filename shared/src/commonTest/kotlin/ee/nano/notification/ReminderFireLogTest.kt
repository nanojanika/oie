package ee.nano.notification

import ee.nano.testsupport.FakeKeyValueStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReminderFireLogTest {

    private val log = FakeKeyValueStore()

    @Test
    fun `forget drops only that person's course`() {
        ReminderFireLog.record(log, null, 7L, 100L)
        ReminderFireLog.record(log, "kid", 7L, 200L)
        ReminderFireLog.record(log, null, 8L, 300L)

        ReminderFireLog.forget(log, null, 7L)

        assertNull(ReminderFireLog.lastFired(log, null, 7L))
        assertEquals(200L, ReminderFireLog.lastFired(log, "kid", 7L))
        assertEquals(300L, ReminderFireLog.lastFired(log, null, 8L))
        assertEquals(setOf("kid|7", "self|8"), log.all().keys)
        ReminderFireLog.forget(log, "", 8L)
        assertEquals(setOf("kid|7"), log.all().keys)
    }

    @Test
    fun `forgetPerson drops every course of that person only - and clear drops everything`() {
        ReminderFireLog.record(log, "kid", 7L, 100L)
        ReminderFireLog.record(log, "kid", 900L, 200L)
        ReminderFireLog.record(log, "kid2", 7L, 300L)
        ReminderFireLog.record(log, null, 7L, 400L)

        ReminderFireLog.forgetPerson(log, "kid")
        assertEquals(setOf("kid2|7", "self|7"), log.all().keys)

        ReminderFireLog.forgetPerson(log, "nobody")
        assertEquals(setOf("kid2|7", "self|7"), log.all().keys)

        ReminderFireLog.clear(log)
        assertEquals(emptySet<String>(), log.all().keys)
    }
}
