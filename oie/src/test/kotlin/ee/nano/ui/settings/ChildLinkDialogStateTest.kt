package ee.nano.ui.settings

import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.LinkedChild
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChildLinkDialogStateTest {

    private val preview = ChildLinkPreview("ABCDEFGH", "child", "Mia", "🐱", isAlreadyLinked = false)

    @Test
    fun `a failing link stops the spinner and keeps the dialog and the typed code`() = runTest {
        val state = ChildLinkDialogState().apply { showLinkDialog = true; linkCodeInput = "ABCDEFGH" }

        state.submitLinkCode({ preview }) { _, _ -> throw IllegalStateException("no database") }

        assertFalse(state.linkingInProgress)
        assertTrue(state.showLinkDialog)
        assertEquals("ABCDEFGH", state.linkCodeInput)
    }

    @Test
    fun `a link cancelled mid-call stops the spinner`() = runTest {
        val state = ChildLinkDialogState().apply { showLinkDialog = true; linkCodeInput = "ABCDEFGH" }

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
        val state = ChildLinkDialogState().apply { showLinkDialog = true; linkCodeInput = "ABCDEFGH" }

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

        val job = launch { state.confirmExistingLink(existing) { _, _ -> awaitCancellation() } }
        runCurrent()
        job.cancel()
        runCurrent()
        assertFalse(state.linkingInProgress)
    }
}
