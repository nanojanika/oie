package ee.nano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DayRecordConstraintsTest {

    @Test
    fun `the guard trigger messages never change`() {
        assertEquals("one self diary entry per date", DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
        assertEquals("one self symptom mark per date", DayRecordConstraints.ONE_SELF_MARK_PER_DATE)
    }
}
