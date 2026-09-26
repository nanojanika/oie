package ee.nano.ui.diary

import ee.nano.domain.model.LinkedChild
import org.junit.Assert.assertEquals
import org.junit.Test

class DiaryReadOnlyReasonTest {

    private val activeChild = child("kid-a", "Mari", inactive = false)
    private val inactiveChild = child("kid-b", "Jaan", inactive = true)
    private val children = listOf(activeChild, inactiveChild)

    @Test
    fun `inactive child selected is read-only and names the child`() {
        assertEquals(
            DiaryReadOnlyReason.ChildInactive("Jaan"),
            resolveDiaryReadOnlyReason(ownInactive = false, selectedChildUid = "kid-b", linkedChildren = children)
        )
    }

    @Test
    fun `active child selected stays editable`() {
        assertEquals(
            DiaryReadOnlyReason.None,
            resolveDiaryReadOnlyReason(ownInactive = false, selectedChildUid = "kid-a", linkedChildren = children)
        )
    }

    @Test
    fun `own inactive account keeps its own reason whoever is selected`() {
        assertEquals(
            DiaryReadOnlyReason.OwnAccountInactive,
            resolveDiaryReadOnlyReason(ownInactive = true, selectedChildUid = null, linkedChildren = children)
        )
        assertEquals(
            DiaryReadOnlyReason.OwnAccountInactive,
            resolveDiaryReadOnlyReason(ownInactive = true, selectedChildUid = "kid-b", linkedChildren = children)
        )
    }

    @Test
    fun `own view or a dependent is not affected by a child's flag`() {
        assertEquals(
            DiaryReadOnlyReason.None,
            resolveDiaryReadOnlyReason(ownInactive = false, selectedChildUid = null, linkedChildren = children)
        )
    }

    @Test
    fun `child turning inactive while viewed flips to read-only`() {
        val before = resolveDiaryReadOnlyReason(false, "kid-a", listOf(activeChild))
        val after = resolveDiaryReadOnlyReason(false, "kid-a", listOf(activeChild.copy(isInactive = true)))

        assertEquals(DiaryReadOnlyReason.None, before)
        assertEquals(DiaryReadOnlyReason.ChildInactive("Mari"), after)
    }

    @Test
    fun `selected child missing from the list is not treated as inactive`() {
        assertEquals(
            DiaryReadOnlyReason.None,
            resolveDiaryReadOnlyReason(ownInactive = false, selectedChildUid = "gone", linkedChildren = children)
        )
    }

    private fun child(uid: String, name: String, inactive: Boolean) =
        LinkedChild(uid = uid, nickname = name, avatar = "🦊", colorIndex = 0, isInactive = inactive)
}
