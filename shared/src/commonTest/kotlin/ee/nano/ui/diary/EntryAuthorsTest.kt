package ee.nano.ui.diary

import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EntryAuthorsTest {

    private val parentView = EntryAuthors.of(
        ownUid = "parent",
        ownNickname = "Ema",
        children = listOf(LinkedChild(uid = "kid", nickname = "Mari", avatar = "🧒", colorIndex = 0)),
        parents = emptyList()
    )

    private val childView = EntryAuthors.of(
        ownUid = "kid",
        ownNickname = "Mari",
        children = emptyList(),
        parents = listOf(LinkedParent(uid = "parent", nickname = "Ema", avatar = "👩"))
    )

    @Test
    fun `one's own record names oneself as the app does elsewhere`() {
        assertEquals("Sisestas: Ema", parentView.lineFor("parent", AppLanguage.ET))
        assertEquals("Entered by: Ema", parentView.lineFor("parent", AppLanguage.EN))
        assertEquals("Sisestas: Minu", EntryAuthors(ownUid = "me").lineFor("me", AppLanguage.ET))
    }

    @Test
    fun `a parent sees a linked child as the author of the child's own record`() {
        assertEquals("Sisestas: Mari", parentView.lineFor("kid", AppLanguage.ET))
    }

    @Test
    fun `a child sees the parent as the author of a record the parent made in the child's data`() {
        assertEquals("Sisestas: Ema", childView.lineFor("parent", AppLanguage.ET))
        assertEquals("Sisestas: Mari", childView.lineFor("kid", AppLanguage.ET))
    }

    @Test
    fun `a record from before the change has no author line and never names the current user`() {
        assertNull(parentView.lineFor(null, AppLanguage.ET))
        assertNull(parentView.lineFor("", AppLanguage.ET))
        assertNull(childView.nameOf(null, AppLanguage.EN))
    }

    @Test
    fun `an author who is neither oneself nor a linked person reads as unknown`() {
        assertEquals("Sisestas: teadmata", parentView.lineFor("someone-else", AppLanguage.ET))
        assertEquals("Entered by: unknown", childView.lineFor("someone-else", AppLanguage.EN))
    }

    @Test
    fun `the calendar state builds the names from the profile - the children and the parents`() {
        val state = buildCalendarSectionState(
            CalendarSyncedInputs(
                profile = UserProfile(nickname = "Mari", firebaseUid = "kid"),
                linkedParents = listOf(LinkedParent(uid = "parent", nickname = "Ema", avatar = "👩"))
            ),
            CalendarLocalInputs()
        )

        assertEquals(childView, state.entryAuthors)
    }
}
