package ee.nano.ui.common

import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkedDaySymptomIdTest {

    @Test
    fun `synthetic symptom ids start below the marked-day id`() {
        assertEquals(-1L, MARKED_DAY_SYMPTOM_ID)
        assertTrue(SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID < MARKED_DAY_SYMPTOM_ID)
    }

    @Test
    fun `the plus count leaves out the marked day and the shown symptom`() {
        assertEquals(1, moreSymptomCount(setOf(MARKED_DAY_SYMPTOM_ID, 5L, 7L)))
        assertEquals(0, moreSymptomCount(setOf(MARKED_DAY_SYMPTOM_ID, 5L)))
        assertEquals(2, moreSymptomCount(setOf(3L, 5L, 7L)))
        assertEquals(0, moreSymptomCount(setOf(MARKED_DAY_SYMPTOM_ID)))
    }

    @Test
    fun `no main source compares a symptom id with a raw -1L`() {
        val raw = Regex("""-1L\s+in\b|\b(id|symptomId|firstSyntheticId)\s*(==|!=|=)\s*-1L\b|nextSyntheticId\s*=\s*-1L\b""")
        val offenders = listOf(
            "shared/src/commonMain/kotlin",
            "shared/src/androidMain/kotlin",
            "shared/src/iosMain/kotlin",
            "androidApp/src/main/kotlin",
        ).map(::repoFile).flatMap { sourceRoot ->
            sourceRoot.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .map { it.relativeTo(sourceRoot).invariantSeparatorsPath to it.readText() }
                .toList()
        }
            .filter { (_, text) -> raw.containsMatchIn(text) }
            .map { it.first }
            .toList()
        assertTrue("Use MARKED_DAY_SYMPTOM_ID instead of -1L in:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }
}
