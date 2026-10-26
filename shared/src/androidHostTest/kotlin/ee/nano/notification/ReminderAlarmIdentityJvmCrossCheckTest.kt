package ee.nano.notification

import kotlin.test.Test
import kotlin.test.assertEquals

class ReminderAlarmIdentityJvmCrossCheckTest {

    @Test
    fun `every identity equals the Android object's`() {
        val people = listOf(null, "", " ", "__self__", "kid-uid-1", "dep-7", "Õie", "x".repeat(200))
        val ids = listOf(0L, 1L, -1L, 42L, 1774677600000L, Long.MAX_VALUE, Long.MIN_VALUE)
        for (person in people) for (id in ids) for (purpose in MedicationReminderIdentity.Purpose.entries) {
            assertEquals(
                MedicationReminderIdentity.id(person, id, purpose),
                ReminderAlarmIdentity.id(person, id, ReminderAlarmIdentity.Purpose.valueOf(purpose.name)),
                "person=$person id=$id purpose=$purpose"
            )
        }
        assertEquals(MedicationReminderIdentity.Purpose.entries.map { it.name }, ReminderAlarmIdentity.Purpose.entries.map { it.name })
    }
}
