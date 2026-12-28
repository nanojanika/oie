package ee.nano.ui.settings

import androidx.compose.runtime.saveable.SaverScope
import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.LinkedChild
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChildLinkDialogStateTest {

    private val preview = ChildLinkPreview("ABCDEFGH", "child", "Mia", "🐱", isAlreadyLinked = false)

    @Test
    fun `a failing link stops the spinner and keeps the dialog and the typed code`() = runTest {
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkCodeInput = "ABCDEFGH"
        }

        state.submitLinkCode({ preview }) { _, _ -> throw IllegalStateException("no database") }

        assertFalse(state.linkingInProgress)
        assertTrue(state.showLinkDialog)
        assertEquals("ABCDEFGH", state.linkCodeInput)
        assertEquals("sync.error.link_failed", state.linkError(lastError = null))
    }

    @Test
    fun `a link cancelled mid-call stops the spinner`() = runTest {
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkCodeInput = "ABCDEFGH"
        }

        val job = launch { state.submitLinkCode({ preview }) { _, _ -> awaitCancellation() } }
        runCurrent()
        assertTrue(state.linkingInProgress)
        job.cancel()
        runCurrent()

        assertFalse(state.linkingInProgress)
        assertTrue(state.showLinkDialog)
    }

    @Test
    fun `a successful link closes the dialog and clears the code`() = runTest {
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkCodeInput = "ABCDEFGH"
        }

        state.submitLinkCode({ preview }) { _, _ -> LinkedChild("child", "Mia", "🐱", 0) }

        assertFalse(state.linkingInProgress)
        assertFalse(state.showLinkDialog)
        assertEquals("", state.linkCodeInput)
    }

    @Test
    fun `a failing or cancelled re-link of an already linked child stops the spinner`() = runTest {
        val existing = preview.copy(isAlreadyLinked = true)
        val state = ChildLinkDialogState().apply { pendingExistingChildLink = existing }

        state.confirmExistingLink(existing) { _, _ -> throw IllegalStateException("no database") }
        assertFalse(state.linkingInProgress)
        assertEquals(existing, state.pendingExistingChildLink)
        assertTrue(state.linkFailed)

        val job = launch { state.confirmExistingLink(existing) { _, _ -> awaitCancellation() } }
        runCurrent()
        job.cancel()
        runCurrent()
        assertFalse(state.linkingInProgress)
    }

    @Test
    fun `a link that returns null keeps the dialog and the code and shows the generic error`() = runTest {
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkCodeInput = "ABCDEFGH"
        }

        state.submitLinkCode({ preview }) { _, _ -> null }

        assertFalse(state.linkingInProgress)
        assertTrue(state.showLinkDialog)
        assertEquals("ABCDEFGH", state.linkCodeInput)
        assertTrue(state.linkFailed)
        assertEquals("sync.error.link_failed", state.linkError(lastError = null))
        assertEquals("sync.error.code_not_found", state.linkError(lastError = "sync.error.code_not_found"))
    }

    @Test
    fun `a preview that returns null keeps the dialog and the code`() = runTest {
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkCodeInput = "ABCDEFGH"
        }

        state.submitLinkCode({ null }) { _, _ -> error("not reached") }

        assertTrue(state.showLinkDialog)
        assertEquals("ABCDEFGH", state.linkCodeInput)
        assertTrue(state.linkFailed)
    }

    @Test
    fun `a new attempt clears the earlier failure`() = runTest {
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkCodeInput = "ABCDEFGH"
            linkFailed = true
        }

        state.submitLinkCode({ preview }) { _, _ -> LinkedChild("child", "Mia", "🐱", 0) }

        assertFalse(state.linkFailed)
        assertNull(state.linkError(lastError = null))
    }

    @Test
    fun `a re-link that returns null keeps the update dialog and shows an error`() = runTest {
        val existing = preview.copy(isAlreadyLinked = true)
        val state = ChildLinkDialogState().apply {
            pendingExistingChildLink = existing
            linkCodeInput = "ABCDEFGH"
        }

        state.confirmExistingLink(existing) { _, _ -> null }

        assertFalse(state.linkingInProgress)
        assertEquals(existing, state.pendingExistingChildLink)
        assertEquals("ABCDEFGH", state.linkCodeInput)
        assertTrue(state.linkFailed)
        assertEquals("sync.error.link_failed", state.linkError(lastError = null))
    }

    @Test
    fun `closing either dialog forgets its failure`() {
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkFailed = true
        }
        state.closeLinkDialog()
        assertFalse(state.showLinkDialog)
        assertFalse(state.linkFailed)

        state.apply {
            pendingExistingChildLink = preview
            linkFailed = true
        }.closeUpdateDialog()
        assertNull(state.pendingExistingChildLink)
        assertFalse(state.linkFailed)
    }

    @Test
    fun `a successful re-link closes the update dialog`() = runTest {
        val existing = preview.copy(isAlreadyLinked = true)
        val state = ChildLinkDialogState().apply {
            pendingExistingChildLink = existing
            linkCodeInput = "ABCDEFGH"
        }

        state.confirmExistingLink(existing) { _, _ -> LinkedChild("child", "Mia", "🐱", 0) }

        assertNull(state.pendingExistingChildLink)
        assertEquals("", state.linkCodeInput)
        assertFalse(state.linkFailed)
    }

    @Test
    fun `open dialogs, the typed code and a pending re-link survive a save and restore`() {
        val existing = preview.copy(isAlreadyLinked = true)
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkCodeInput = "ABCD"
            linkFailed = true
            pendingExistingChildLink = existing
            childToUnlinkUid = "child-2"
            linkingInProgress = true
        }

        val saved = with(ChildLinkDialogState.StateSaver) { SaverScope { true }.save(state) }!!
        val restored = ChildLinkDialogState.StateSaver.restore(saved)!!

        assertTrue(restored.showLinkDialog)
        assertEquals("ABCD", restored.linkCodeInput)
        assertTrue(restored.linkFailed)
        assertEquals(existing, restored.pendingExistingChildLink)
        assertEquals("child-2", restored.childToUnlinkUid)
        assertFalse(restored.linkingInProgress)
    }

    @Test
    fun `nothing open restores to nothing open`() {
        val saved = with(ChildLinkDialogState.StateSaver) { SaverScope { true }.save(ChildLinkDialogState()) }!!
        val restored = ChildLinkDialogState.StateSaver.restore(saved)!!

        assertFalse(restored.showLinkDialog)
        assertNull(restored.pendingExistingChildLink)
        assertNull(restored.childToUnlinkUid)
    }

    @Test
    fun `the edit that brings the eighth code character asks for exactly one call`() {
        val state = ChildLinkDialogState().apply { showLinkDialog = true }

        val asks = "ABCDEFGH".indices.map { end -> state.onCodeEdited("abcdefgh".take(end + 1)) }

        assertEquals(List(7) { false } + true, asks)
        assertEquals("ABCDEFGH", state.linkCodeInput)
        assertTrue(state.canSubmitLinkCode)
    }

    @Test
    fun `a pasted code with a space or a hyphen asks for the call with the code characters only`() {
        val state = ChildLinkDialogState().apply { showLinkDialog = true }

        assertTrue(state.onCodeEdited("abcd efgh"))
        assertEquals("ABCDEFGH", state.linkCodeInput)

        assertFalse(state.onCodeEdited("ABCD-EFGH"))
        assertEquals("ABCDEFGH", state.linkCodeInput)

        state.onCodeEdited("")
        assertTrue(state.onCodeEdited("JKLM-NPQR"))
        assertEquals("JKLMNPQR", state.linkCodeInput)
    }

    @Test
    fun `characters outside the code alphabet are dropped and never complete a code`() {
        val state = ChildLinkDialogState().apply { showLinkDialog = true }

        assertFalse(state.onCodeEdited("ABCDEFGO"))
        assertEquals("ABCDEFG", state.linkCodeInput)
        assertFalse(state.onCodeEdited("ABCDEFG 0I1-"))
        assertEquals("ABCDEFG", state.linkCodeInput)
        assertFalse(state.canSubmitLinkCode)
    }

    @Test
    fun `a full field edited to the same code asks for no call, after a failed call too`() = runTest {
        val state = ChildLinkDialogState().apply { showLinkDialog = true }
        assertTrue(state.onCodeEdited("ABCDEFGH"))
        state.submitLinkCode({ preview }) { _, _ -> null }
        assertTrue(state.linkFailed)

        assertFalse(state.onCodeEdited("ABCDEFGH"))
        assertFalse(state.onCodeEdited("ABCDEFGHJ"))
        assertFalse(state.onCodeEdited("ABCD EFGH"))

        assertEquals("ABCDEFGH", state.linkCodeInput)
        assertTrue(state.linkFailed)
        assertTrue(state.canSubmitLinkCode)
    }

    @Test
    fun `deleting and retyping the last character, or correcting one, asks for a new call`() {
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkCodeInput = "ABCDEFGH"
            linkFailed = true
        }

        assertFalse(state.onCodeEdited("ABCDEFG"))
        assertFalse(state.canSubmitLinkCode)
        assertTrue(state.onCodeEdited("ABCDEFGH"))

        assertTrue(state.onCodeEdited("ABCDEFGJ"))
        assertEquals("ABCDEFGJ", state.linkCodeInput)
        assertTrue(state.onCodeEdited("ABCXDEFGJ"))
        assertEquals("ABCXDEFG", state.linkCodeInput)
    }

    @Test
    fun `no edit is taken and no call is asked for while a call runs`() = runTest {
        val state = ChildLinkDialogState().apply { showLinkDialog = true }
        assertTrue(state.onCodeEdited("ABCDEFGH"))

        val job = launch { state.submitLinkCode({ preview }) { _, _ -> awaitCancellation() } }
        runCurrent()
        assertTrue(state.linkingInProgress)
        assertFalse(state.canSubmitLinkCode)

        assertFalse(state.onCodeEdited("ABCDEFG"))
        assertFalse(state.onCodeEdited("JKLMNPQR"))
        assertEquals("ABCDEFGH", state.linkCodeInput)

        job.cancel()
        runCurrent()
        assertTrue(state.canSubmitLinkCode)
        assertTrue(state.onCodeEdited("JKLMNPQR"))
    }

    @Test
    fun `an edit that arrives after the dialog closed, such as the field's last value on blur, asks for nothing`() = runTest {
        val state = ChildLinkDialogState().apply { showLinkDialog = true }
        assertTrue(state.onCodeEdited("ABCDEFGH"))
        state.submitLinkCode({ preview }) { _, _ -> LinkedChild("child", "Mia", "🐱", 0) }
        assertFalse(state.showLinkDialog)

        assertFalse(state.onCodeEdited("ABCDEFGH"))
        assertEquals("", state.linkCodeInput)

        val existing = ChildLinkDialogState().apply { showLinkDialog = true }
        assertTrue(existing.onCodeEdited("ABCDEFGH"))
        existing.submitLinkCode({ preview.copy(isAlreadyLinked = true) }) { _, _ -> error("not reached") }
        assertFalse(existing.onCodeEdited("JKLMNPQR"))
        assertEquals("ABCDEFGH", existing.linkCodeInput)
    }

    @Test
    fun `only the first start of a link is taken until that call ends`() = runTest {
        val state = ChildLinkDialogState().apply {
            showLinkDialog = true
            linkCodeInput = "ABCDEFGH"
        }

        assertTrue(state.beginLink())
        assertFalse(state.beginLink())
        assertTrue(state.linkingInProgress)

        state.submitLinkCode({ null }) { _, _ -> error("not reached") }
        assertFalse(state.linkingInProgress)
        assertTrue(state.beginLink())
    }
}
