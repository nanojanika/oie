package ee.nano.sync

import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncServiceRoleTest {

    @Test
    fun `UserRole fromKey returns correct role`() {
        assertEquals(UserRole.CHILD,  UserRole.fromKey("child"))
        assertEquals(UserRole.PARENT, UserRole.fromKey("parent"))
        assertEquals(UserRole.CHILD,  UserRole.fromKey("unknown"))
    }

    @Test
    fun `UserProfile isParent and isChild helpers work correctly`() {
        val child = UserProfile(role = UserProfile.ROLE_CHILD)
        assertTrue(child.isChild)
        assertFalse(child.isParent)

        val parent = UserProfile(role = UserProfile.ROLE_PARENT)
        assertTrue(parent.isParent)
        assertFalse(parent.isChild)
    }

    @Test
    fun `UserProfile resolvedDefaultTab depends on role when empty`() {
        val child = UserProfile(role = UserProfile.ROLE_CHILD, defaultTab = "")
        assertEquals(UserProfile.DEFAULT_TAB_SYMPTOM, child.resolvedDefaultTab)

        val parent = UserProfile(role = UserProfile.ROLE_PARENT, defaultTab = "")
        assertEquals(UserProfile.DEFAULT_TAB_OIE, parent.resolvedDefaultTab)

        val custom = UserProfile(role = UserProfile.ROLE_CHILD, defaultTab = UserProfile.DEFAULT_TAB_ALLERGY)
        assertEquals(UserProfile.DEFAULT_TAB_ALLERGY, custom.resolvedDefaultTab)
    }
}
