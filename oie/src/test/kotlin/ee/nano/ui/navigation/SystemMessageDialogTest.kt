package ee.nano.ui.navigation

import ee.nano.domain.model.SystemMessage
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.appViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SystemMessageDialogTest {

    @Test
    fun `the dialog shows the first dialog-type message and never a notification-only one`() {
        val notice = SystemMessage(id = "n", type = "child_linked")
        val removal = SystemMessage(id = "r", type = "removal")
        val denied = SystemMessage(id = "d", type = "role_denied")

        assertNull(dialogSystemMessage(listOf(notice)))
        assertEquals(removal, dialogSystemMessage(listOf(notice, removal, denied)))
        assertEquals("a dismissed one waits for the listener without showing again", denied, dialogSystemMessage(listOf(removal, denied), setOf("r")))
    }

    @Test
    fun `each dialog type has its own title and body`() {
        assertEquals("settings.account.parent_removed_title" to "settings.account.parent_removed_body", systemMessageTextKeys("removal"))
        assertEquals("settings.account.delete_approved_title" to "settings.account.delete_approved_body", systemMessageTextKeys("delete_approved"))
        assertEquals("settings.role.denied_title" to "settings.role.denied_body", systemMessageTextKeys("role_denied"))
        assertNull("an unknown type gets no borrowed text", systemMessageTextKeys("something_new"))
    }

    @Test
    fun `the app view model passes the role's messages through and a dismissal deletes the message`() {
        val sync = FakeSyncRoles()
        val vm = appViewModel(sync = sync)

        assertSame(sync.systemMessages, vm.systemMessages)
        vm.dismissSystemMessage("r")
        vm.dismissSystemMessage("r")
        assertEquals("one delete for a repeated tap", listOf(FakeSyncRoles.Call("deleteMessage", listOf("r"))), sync.calls)
        assertEquals(setOf("r"), vm.dismissedMessageIds.value)
    }
}
