package ee.nano.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnalysisRangeTest {

    @Test
    fun `a period of up to 366 days passes and a longer one is too long`() {
        assertFalse(isAnalysisRangeTooLong("2025-01-01", "2025-01-01"))
        assertFalse(isAnalysisRangeTooLong("2025-01-01", "2026-01-02"))
        assertTrue(isAnalysisRangeTooLong("2025-01-01", "2026-01-03"))
        assertFalse(isAnalysisRangeTooLong("2025-01-01T23:00:00Z", "2026-01-02T01:00:00Z"), "a timestamp is cut to its date")
        assertFalse(isAnalysisRangeTooLong("", "2026-01-02"), "an unparseable date is left to the load")
        assertFalse(isAnalysisRangeTooLong("2025-13-01", "garbage"))
    }
}
