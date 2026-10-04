package ee.nano.ui.common

import ee.nano.domain.model.PersonTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersonTargetIdsTest {

    @Test
    fun `self maps to null`() {
        assertNull(PersonTarget.Self.targetUid())
    }

    @Test
    fun `linked child maps to its uid`() {
        assertEquals("child-1", PersonTarget.LinkedChild("child-1").targetUid())
    }

    @Test
    fun `managed dependent maps to its id`() {
        assertEquals("dep-1", PersonTarget.ManagedDependent("dep-1").targetUid())
    }
}
