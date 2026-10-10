package ee.nano.ui.diary

import ee.nano.domain.model.LinkedChild
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun `selected child missing from the loaded list is read-only as no longer linked`() {
        assertEquals(
            DiaryReadOnlyReason.ChildNotLinked,
            resolveDiaryReadOnlyReason(ownInactive = false, selectedChildUid = "gone", linkedChildren = children)
        )
    }

    @Test
    fun `a selected child is read-only while the linked children are still loading`() {
        assertEquals(
            DiaryReadOnlyReason.ChildLoading,
            resolveDiaryReadOnlyReason(false, "kid-a", emptyList(), linkedChildrenLoaded = false)
        )
        assertEquals(
            DiaryReadOnlyReason.ChildLoading,
            resolveDiaryReadOnlyReason(false, "kid-a", children, linkedChildrenLoaded = false)
        )
    }

    @Test
    fun `loading affects neither the own view nor the own closure`() {
        assertEquals(
            DiaryReadOnlyReason.None,
            resolveDiaryReadOnlyReason(false, null, emptyList(), linkedChildrenLoaded = false)
        )
        assertEquals(
            DiaryReadOnlyReason.OwnAccountInactive,
            resolveDiaryReadOnlyReason(true, "kid-a", emptyList(), linkedChildrenLoaded = false)
        )
    }

    @Test
    fun `once loaded the child's own flag decides`() {
        assertEquals(DiaryReadOnlyReason.None, resolveDiaryReadOnlyReason(false, "kid-a", children, true))
        assertEquals(DiaryReadOnlyReason.ChildInactive("Jaan"), resolveDiaryReadOnlyReason(false, "kid-b", children, true))
    }

    @Test
    fun `switching person closes the sheets`() {
        assertTrue(shouldCloseDiarySheets("kid-a", DiaryReadOnlyReason.None, "kid-b", DiaryReadOnlyReason.None))
        assertTrue(shouldCloseDiarySheets("kid-a", DiaryReadOnlyReason.None, null, DiaryReadOnlyReason.None))
    }

    @Test
    fun `turning read-only closes the sheets, turning writable does not`() {
        val closed = DiaryReadOnlyReason.ChildInactive("Mari")
        assertTrue(shouldCloseDiarySheets("kid-a", DiaryReadOnlyReason.None, "kid-a", closed))
        assertTrue(shouldCloseDiarySheets(null, DiaryReadOnlyReason.None, null, DiaryReadOnlyReason.OwnAccountInactive))
        assertTrue(shouldCloseDiarySheets("kid-a", DiaryReadOnlyReason.ChildLoading, "kid-a", closed))
        assertFalse(shouldCloseDiarySheets("kid-a", DiaryReadOnlyReason.ChildLoading, "kid-a", DiaryReadOnlyReason.None))
        assertFalse(shouldCloseDiarySheets("kid-a", closed, "kid-a", closed))
        assertFalse(shouldCloseDiarySheets("kid-a", DiaryReadOnlyReason.None, "kid-a", DiaryReadOnlyReason.None))
        assertFalse(shouldCloseDiarySheets("kid-a", closed, "kid-a", DiaryReadOnlyReason.ChildInactive("Mari-Liis")))
    }

    @Test
    fun `a renamed closed child keeps its kind`() {
        assertEquals(DiaryReadOnlyReason.ChildInactive("Mari").kind, DiaryReadOnlyReason.ChildInactive("Mari-Liis").kind)
        assertEquals(ReadOnlyKind.CHILD_LOADING, DiaryReadOnlyReason.ChildLoading.kind)
    }

    @Test
    fun `loading alone closes nothing, a closed child found after it does`() {
        assertFalse(shouldCloseDiarySheets("kid-a", ReadOnlyKind.NONE, "kid-a", DiaryReadOnlyReason.ChildLoading))
        assertFalse(shouldCloseDiarySheets("kid-a", ReadOnlyKind.NONE, "kid-a", DiaryReadOnlyReason.None))
        assertTrue(shouldCloseDiarySheets("kid-a", ReadOnlyKind.NONE, "kid-a", DiaryReadOnlyReason.ChildInactive("Mari")))
        assertFalse(shouldCloseDiarySheets("kid-a", DiaryReadOnlyReason.None, "kid-a", DiaryReadOnlyReason.ChildLoading))
        assertTrue(shouldCloseDiarySheets("kid-a", ReadOnlyKind.NONE, "kid-b", DiaryReadOnlyReason.ChildLoading))
        assertTrue(shouldCloseDiarySheets("kid-b", ReadOnlyKind.CHILD_LOADING, "kid-b", DiaryReadOnlyReason.ChildInactive("Jaan")))
    }

    @Test
    fun `the banner names why the diary is read-only`() {
        assertEquals(
            "The child's details are still loading. The diary can be changed once they have loaded.",
            diaryReadOnlyMessage(DiaryReadOnlyReason.ChildLoading, AppLanguage.EN)
        )
        assertEquals(
            "The account of Mari is closed, so their diary can't be changed.",
            diaryReadOnlyMessage(DiaryReadOnlyReason.ChildInactive("Mari"), AppLanguage.EN)
        )
        assertEquals(
            "This child is no longer linked to your account, so their diary can't be changed.",
            diaryReadOnlyMessage(DiaryReadOnlyReason.ChildNotLinked, AppLanguage.EN)
        )
    }

    private fun child(uid: String, name: String, inactive: Boolean) =
        LinkedChild(uid = uid, nickname = name, avatar = "🦊", colorIndex = 0, isInactive = inactive)
}
