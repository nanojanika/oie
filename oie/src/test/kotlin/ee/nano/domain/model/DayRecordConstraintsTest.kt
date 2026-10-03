package ee.nano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayRecordConstraintsTest {

    @Test
    fun `the guard trigger messages never change`() {
        assertEquals("one self diary entry per date", DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
        assertEquals("one self symptom mark per date", DayRecordConstraints.ONE_SELF_MARK_PER_DATE)
    }

    @Test
    fun `the one-entry rule is the guard trigger or the diary entries unique index`() {
        assertTrue(DayRecordConstraints.isOneEntryPerDateViolation(RuntimeException("abort: one self diary entry per date (code 1811)")))
        assertTrue(DayRecordConstraints.isOneEntryPerDateViolation(RuntimeException("UNIQUE constraint failed: diary_entries.date, diary_entries.target_uid")))
        assertFalse(DayRecordConstraints.isOneEntryPerDateViolation(RuntimeException("one self symptom mark per date")))
        assertFalse(DayRecordConstraints.isOneEntryPerDateViolation(RuntimeException("FOREIGN KEY constraint failed")))
        assertFalse(DayRecordConstraints.isOneEntryPerDateViolation(RuntimeException()))
    }

    @Test
    fun `the one-mark rule is the mark guard trigger only`() {
        assertTrue(DayRecordConstraints.isOneMarkPerDateViolation(RuntimeException("abort: one self symptom mark per date (code 1811)")))
        assertFalse(DayRecordConstraints.isOneMarkPerDateViolation(RuntimeException("UNIQUE constraint failed: symptom_marks.date, symptom_marks.target_uid")))
        assertFalse(DayRecordConstraints.isOneMarkPerDateViolation(RuntimeException()))
    }
}
