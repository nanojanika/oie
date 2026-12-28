package ee.nano.ui.diary

import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DoseTakersTest {

    private val course = MedicationEntry(id = 9L, medicationId = 7L, startDate = DAY, remoteId = 900L)

    @Test
    fun `today's own dose names who marked it and another day reads the day's log`() {
        val takers = DoseTakers(
            today = DAY,
            takenTodayBy = mapOf(9L to "me"),
            localLogs = listOf(MedicationTakenLog(medicationEntryId = 9L, date = EARLIER, takenByUid = "parent"))
        )

        assertEquals("me", takers.takerOf(9L, DAY))
        assertEquals("parent", takers.takerOf(9L, EARLIER))
        assertNull(takers.takerOf(9L, "2026-06-01"))
        assertNull(takers.takerOf(10L, DAY))
    }

    @Test
    fun `a synced dose is found by the course's own id or by its synced id`() {
        val takers = DoseTakers(
            today = DAY,
            courses = listOf(course),
            syncedLogs = listOf(
                MedicationTakenLog(id = 1L, medicationEntryId = 900L, date = DAY, takenByUid = "parent"),
                MedicationTakenLog(id = 2L, medicationEntryId = 9L, date = EARLIER, takenByUid = "kid")
            )
        )

        assertEquals("parent", takers.takerOf(9L, DAY))
        assertEquals("kid", takers.takerOf(9L, EARLIER))
    }

    @Test
    fun `a local dose without a taker falls back to the synced copy and stays empty without one`() {
        val synced = MedicationTakenLog(medicationEntryId = 9L, date = DAY, takenByUid = "parent")

        assertEquals("parent", DoseTakers(today = DAY, takenTodayBy = mapOf(9L to null), syncedLogs = listOf(synced)).takerOf(9L, DAY))
        assertNull(DoseTakers(today = DAY, takenTodayBy = mapOf(9L to null)).takerOf(9L, DAY))
        assertNull(DoseTakers(today = DAY, localLogs = listOf(MedicationTakenLog(medicationEntryId = 9L, date = DAY))).takerOf(9L, DAY))
    }

    @Test
    fun `the calendar state carries today's takers - the open day's logs and the shown person's synced logs`() {
        val log = MedicationTakenLog(medicationEntryId = 900L, date = DAY, takenByUid = "parent")
        val state = buildCalendarSectionState(
            CalendarSyncedInputs(
                context = SelectedAppContext(activePerson = PersonTarget.LinkedChild("kid")),
                linkedChildren = listOf(LinkedChild(uid = "kid", nickname = "Mari", avatar = "🧒", colorIndex = 0)),
                children = SyncedPersonMaps(medicationTakenLogs = mapOf("kid" to listOf(log), "other" to listOf(log.copy(takenByUid = "x"))))
            ),
            CalendarLocalInputs(currentDay = DAY, takenTodayBy = mapOf(9L to "me"))
        )

        assertEquals(DAY, state.doseTakers.today)
        assertEquals(mapOf(9L to "me"), state.doseTakers.takenTodayBy)
        assertEquals(listOf(log), state.doseTakers.syncedLogs)
    }

    @Test
    fun `two parents of one child - each parent's device names the other on the child's records`() {
        val parents = listOf(LinkedParent("pa", "Ema", "👩"), LinkedParent("pb", "Isa", "👨"))
        fun parentA(shown: PersonTarget) = buildCalendarSectionState(
            CalendarSyncedInputs(
                context = SelectedAppContext(activePerson = shown),
                profile = UserProfile(nickname = "Ema", firebaseUid = "pa"),
                linkedChildren = listOf(LinkedChild(uid = "kid", nickname = "Mari", avatar = "🧒", colorIndex = 0)),
                childrenLinkedParents = mapOf("kid" to parents)
            ),
            CalendarLocalInputs()
        ).entryAuthors

        val onChild = parentA(PersonTarget.LinkedChild("kid"))
        assertEquals("Sisestas: Isa", onChild.lineFor("pb", AppLanguage.ET))
        assertEquals("Sisestas: Ema", onChild.lineFor("pa", AppLanguage.ET))
        assertEquals("Sisestas: Mari", onChild.lineFor("kid", AppLanguage.ET))
        assertEquals("Sisestas: teadmata", onChild.lineFor("former-parent", AppLanguage.ET))
        assertEquals("Sisestas: teadmata", parentA(PersonTarget.Self).lineFor("pb", AppLanguage.ET))
    }

    @Test
    fun `the child sees both parents by name and a former parent as unknown`() {
        val child = buildCalendarSectionState(
            CalendarSyncedInputs(
                profile = UserProfile(nickname = "Mari", firebaseUid = "kid"),
                linkedParents = listOf(LinkedParent("pa", "Ema", "👩"), LinkedParent("pb", "Isa", "👨"))
            ),
            CalendarLocalInputs()
        ).entryAuthors

        assertEquals(
            listOf("Sisestas: Ema", "Sisestas: Isa", "Sisestas: Mari", "Sisestas: teadmata"),
            listOf("pa", "pb", "kid", "former-parent").map { child.lineFor(it, AppLanguage.ET) }
        )
    }

    @Test
    fun `a caregiver's own devices name the caregiver on a dependent's records`() {
        val caregiver = buildCalendarSectionState(
            CalendarSyncedInputs(
                context = SelectedAppContext(activePerson = PersonTarget.ManagedDependent("dep")),
                profile = UserProfile(nickname = "Ema", firebaseUid = "pa")
            ),
            CalendarLocalInputs()
        ).entryAuthors

        assertEquals("Sisestas: Ema", caregiver.lineFor("pa", AppLanguage.ET))
    }

    private companion object {
        const val DAY = "2026-06-15"
        const val EARLIER = "2026-06-10"
    }
}
