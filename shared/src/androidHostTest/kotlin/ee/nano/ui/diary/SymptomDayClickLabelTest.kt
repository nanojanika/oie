package ee.nano.ui.diary

import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SymptomDayClickLabelTest {

    @Test
    fun `an unmarked day offers to mark it`() {
        assertEquals("Märgi päev", symptomDayClickLabel(isMarked = false, isReadOnly = false, lang = AppLanguage.ET))
        assertEquals("Mark day", symptomDayClickLabel(isMarked = false, isReadOnly = false, lang = AppLanguage.EN))
    }

    @Test
    fun `a marked day offers to remove the mark`() {
        assertEquals("Eemalda märge", symptomDayClickLabel(isMarked = true, isReadOnly = false, lang = AppLanguage.ET))
        assertEquals("Remove mark", symptomDayClickLabel(isMarked = true, isReadOnly = false, lang = AppLanguage.EN))
    }

    @Test
    fun `a read-only day offers no action`() {
        assertNull(symptomDayClickLabel(isMarked = true, isReadOnly = true, lang = AppLanguage.ET))
        assertNull(symptomDayClickLabel(isMarked = false, isReadOnly = true, lang = AppLanguage.EN))
    }
}
