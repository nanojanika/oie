package ee.nano.sync

import ee.nano.testsupport.FakeFirestore
import org.junit.Assert.assertEquals
import org.junit.Test

class MarksRootTest {

    private val db = FakeFirestore().db

    @Test
    fun `a dependent's records live under the signed-in parent's dependents`() {
        assertEquals("marks/parent/dependents/dep1", db.marksRoot("parent", "dep1", isDependent = true).path)
    }

    @Test
    fun `the owner's and a linked child's records live at their own uid`() {
        assertEquals("marks/me", db.marksRoot("me", "me", isDependent = false).path)
        assertEquals("marks/kid", db.marksRoot("me", "kid", isDependent = false).path)
    }
}
