package ee.nano.ui.analysis

import ee.nano.domain.analysis.OieValueSummary
import ee.nano.domain.analysis.SymptomOieSummary
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymptomOiePresentationTest {

    @Test
    fun `average formatter follows language and removes unnecessary decimals`() {
        assertEquals("15", formatOieAverage(15f, AppLanguage.ET))
        assertEquals("12,5", formatOieAverage(12.5f, AppLanguage.ET))
        assertEquals("12.5", formatOieAverage(12.5f, AppLanguage.EN))
        assertEquals("12.4", formatOieAverage(12.44f, AppLanguage.EN))
    }

    @Test
    fun `accessibility text identifies symptom pollen average and localized unit`() {
        val oieValue = OieValueSummary(OieIndicator.BIRCH, 12.5f)

        assertEquals(
            "Aevastamine: Kask, keskmine mõõdetud väärtus 12,5 tk/m³ (0 korda: 0 ravimiga, 0 ravimita, 0 korda mõõdetud)",
            oieValueAccessibilityText("Aevastamine", oieValue, AppLanguage.ET)
        )
        assertEquals(
            "Sneezing: Birch, average measured value 12.5 particles/m³ (0 times: 0 with medication, 0 without, 0 times measured)",
            oieValueAccessibilityText("Sneezing", oieValue, AppLanguage.EN)
        )
    }

    @Test
    fun `accessibility formatting preserves placeholder-like custom symptom text`() {
        val oieValue = OieValueSummary(OieIndicator.BIRCH, 4f)

        assertEquals(
            "Custom {oie} {value} {unit}: Birch, average measured value 4 particles/m³ (0 times: 0 with medication, 0 without, 0 times measured)",
            oieValueAccessibilityText(
                "Custom {oie} {value} {unit}",
                oieValue,
                AppLanguage.EN
            )
        )
    }

    @Test
    fun `strong allergen hint shows when only the marked-day card has a band tie-break`() {
        val tieBreak = listOf(
            OieValueSummary(OieIndicator.BIRCH, 5f, totalCount = 2),
            OieValueSummary(OieIndicator.GRASS, 50f, totalCount = 2)
        )
        val noTieBreak = SymptomOieSummary(
            symptom = SymptomRecord(id = 1, nameEt = "Nohu", icon = ""),
            oieValues = listOf(
                OieValueSummary(OieIndicator.BIRCH, 5f, totalCount = 3),
                OieValueSummary(OieIndicator.GRASS, 50f, totalCount = 1)
            ),
            totalCount = 3
        )

        assertTrue(showStrongAllergenHint(tieBreak, listOf(noTieBreak)))
        assertTrue(showStrongAllergenHint(emptyList(), listOf(noTieBreak.copy(oieValues = tieBreak))))
        assertFalse(showStrongAllergenHint(noTieBreak.oieValues, listOf(noTieBreak)))
        assertFalse(showStrongAllergenHint(emptyList(), emptyList()))
    }

    @Test
    fun `talkback text is the same as the pre regex fill for every language, pollen and count`() {
        val names = listOf("Aevastamine", "Custom {oie} {value} {unit}", "{symptom}", "a{b}c{", "}{", "")
        val averages = listOf(0f, 0.04f, 0.05f, 1f, 12.44f, 12.45f, 999.95f, 12345.6f)
        val counts = listOf(0, 1, 2, 17)
        var checked = 0
        for (lang in AppLanguage.entries) for (indicator in OieIndicator.entries) for (name in names) {
            for (average in averages) for (count in counts) {
                val value = OieValueSummary(
                    indicator, average, totalCount = count, medicatedCount = count / 2,
                    nonMedicatedCount = count - count / 2, exposedCount = count + 1
                )
                assertEquals(regexAccessibilityText(name, value, lang), oieValueAccessibilityText(name, value, lang))
                checked++
            }
        }
        assertEquals(AppLanguage.entries.size * OieIndicator.entries.size * names.size * averages.size * counts.size, checked)
    }

    @Test
    fun `the cached average formatter gives a fresh formatter's text on every thread`() {
        val values = (0..2000).map { it * 0.37f } + listOf(0.05f, 0.15f, 12.45f, 1_000_000f)
        val failures = java.util.concurrent.atomic.AtomicInteger()
        val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val start = java.util.concurrent.CountDownLatch(1)
        val threads = (1..4).map {
            Thread {
                try {
                    start.await()
                    repeat(5) {
                        for (lang in AppLanguage.entries) for (value in values) {
                            if (formatOieAverage(value, lang) != freshFormat(value, lang)) failures.incrementAndGet()
                        }
                    }
                } catch (error: Throwable) {
                    errors += error
                }
            }
        }
        threads.forEach { it.start() }
        start.countDown()
        threads.forEach { it.join() }
        assertEquals(emptyList<Throwable>(), errors.toList())
        assertEquals(0, failures.get())
    }

    @Test
    fun `the placeholder fill matches the pre regex on odd templates`() {
        val templates = listOf(
            "", "{", "}", "}{", "{}", "{{value}}", "{a{symptom}", "{foo}{unit}", "x{value", "{value}",
            "{symptom}: {oie}, {value} {unit}", "{symptom}{symptom}", "{ value}", "{VALUE}", "end {unit}"
        )
        val values = mapOf("symptom" to "S {oie}", "oie" to "P", "value" to "", "unit" to "u}")
        val regex = Regex("\\{(symptom|oie|value|unit)\\}")
        templates.forEach { template ->
            assertEquals(
                template,
                regex.replace(template) { values.getValue(it.groupValues[1]) },
                fillPlaceholders(template) { values[it] }
            )
        }
    }

    private fun freshFormat(value: Float, lang: AppLanguage): String =
        java.text.NumberFormat.getNumberInstance(localeFor(lang)).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 1
            isGroupingUsed = false
        }.format(value.toDouble())

    private fun regexAccessibilityText(symptomName: String, oieValue: OieValueSummary, lang: AppLanguage): String {
        val countBreakdown = AppStrings.getPlural("analysis.count_with_breakdown", oieValue.totalCount, lang)
            .replace("{total}", oieValue.totalCount.toString())
            .replace("{medicated}", oieValue.medicatedCount.toString())
            .replace("{nonMedicated}", oieValue.nonMedicatedCount.toString())
        val exposureInfo = AppStrings.getPlural("analysis.exposure_info", oieValue.exposedCount, lang)
            .replace("{exposed}", oieValue.exposedCount.toString())
        val replacements = mapOf(
            "symptom" to symptomName,
            "oie" to oieValue.indicator.displayName(lang),
            "value" to freshFormat(oieValue.averageValue, lang),
            "unit" to AppStrings.get("season.unit", lang)
        )
        val base = Regex("\\{(symptom|oie|value|unit)\\}").replace(
            AppStrings.get("analysis.symptom_oie.accessibility", lang)
        ) { match -> replacements.getValue(match.groupValues[1]) }
        return "$base ($countBreakdown, $exposureInfo)"
    }
}
