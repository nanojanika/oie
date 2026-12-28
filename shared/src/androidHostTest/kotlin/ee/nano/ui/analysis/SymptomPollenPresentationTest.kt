package ee.nano.ui.analysis

import ee.nano.domain.analysis.PollenValueSummary
import ee.nano.domain.analysis.SymptomPollenSummary
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymptomPollenPresentationTest {

    @Test
    fun `average formatter follows language and removes unnecessary decimals`() {
        assertEquals("15", formatPollenAverage(15f, AppLanguage.ET))
        assertEquals("12,5", formatPollenAverage(12.5f, AppLanguage.ET))
        assertEquals("12.5", formatPollenAverage(12.5f, AppLanguage.EN))
        assertEquals("12.4", formatPollenAverage(12.44f, AppLanguage.EN))
    }

    @Test
    fun `accessibility text identifies symptom pollen average and localized unit`() {
        val pollenValue = PollenValueSummary(PollenIndicator.BIRCH, 12.5f)

        assertEquals(
            "Aevastamine: Kask, keskmine mõõdetud väärtus 12,5 tk/m³ (0 korda: 0 ravimiga, 0 ravimita, 0 korda mõõdetud)",
            pollenValueAccessibilityText("Aevastamine", pollenValue, AppLanguage.ET)
        )
        assertEquals(
            "Sneezing: Birch, average measured value 12.5 particles/m³ (0 times: 0 with medication, 0 without, 0 times measured)",
            pollenValueAccessibilityText("Sneezing", pollenValue, AppLanguage.EN)
        )
    }

    @Test
    fun `accessibility formatting preserves placeholder-like custom symptom text`() {
        val pollenValue = PollenValueSummary(PollenIndicator.BIRCH, 4f)

        assertEquals(
            "Custom {pollen} {value} {unit}: Birch, average measured value 4 particles/m³ (0 times: 0 with medication, 0 without, 0 times measured)",
            pollenValueAccessibilityText(
                "Custom {pollen} {value} {unit}",
                pollenValue,
                AppLanguage.EN
            )
        )
    }

    @Test
    fun `strong allergen hint shows when only the marked-day card has a band tie-break`() {
        val tieBreak = listOf(
            PollenValueSummary(PollenIndicator.BIRCH, 5f, totalCount = 2),
            PollenValueSummary(PollenIndicator.GRASS, 50f, totalCount = 2)
        )
        val noTieBreak = SymptomPollenSummary(
            symptom = SymptomRecord(id = 1, nameEt = "Nohu", icon = ""),
            pollenValues = listOf(
                PollenValueSummary(PollenIndicator.BIRCH, 5f, totalCount = 3),
                PollenValueSummary(PollenIndicator.GRASS, 50f, totalCount = 1)
            ),
            totalCount = 3
        )

        assertTrue(showStrongAllergenHint(tieBreak, listOf(noTieBreak)))
        assertTrue(showStrongAllergenHint(emptyList(), listOf(noTieBreak.copy(pollenValues = tieBreak))))
        assertFalse(showStrongAllergenHint(noTieBreak.pollenValues, listOf(noTieBreak)))
        assertFalse(showStrongAllergenHint(emptyList(), emptyList()))
    }

    @Test
    fun `talkback text is the same as the earlier regex fill for every language, pollen and count`() {
        val names = listOf("Aevastamine", "Custom {pollen} {value} {unit}", "{symptom}", "a{b}c{", "}{", "")
        val averages = listOf(0f, 0.04f, 0.05f, 1f, 12.44f, 12.45f, 999.95f, 12345.6f)
        val counts = listOf(0, 1, 2, 17)
        var checked = 0
        for (lang in AppLanguage.entries) for (indicator in PollenIndicator.entries) for (name in names) {
            for (average in averages) for (count in counts) {
                val value = PollenValueSummary(
                    indicator,
                    average,
                    totalCount = count,
                    medicatedCount = count / 2,
                    nonMedicatedCount = count - count / 2,
                    exposedCount = count + 1
                )
                assertEquals(regexAccessibilityText(name, value, lang), pollenValueAccessibilityText(name, value, lang))
                checked++
            }
        }
        assertEquals(AppLanguage.entries.size * PollenIndicator.entries.size * names.size * averages.size * counts.size, checked)
    }

    @Test
    fun `the cached average formatter gives a fresh formatter's text on every thread`() {
        val values = (0..2000).map { it * 0.37f } + listOf(0.05f, 0.15f, 12.45f, 1_000_000f)
        val failures = AtomicInteger()
        val errors = ConcurrentLinkedQueue<Throwable>()
        val start = CountDownLatch(1)
        val threads = (1..4).map {
            Thread {
                try {
                    start.await()
                    repeat(5) {
                        for (lang in AppLanguage.entries) for (value in values) {
                            if (formatPollenAverage(value, lang) != freshFormat(value, lang)) failures.incrementAndGet()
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
    fun `the placeholder fill matches the earlier regex on odd templates`() {
        val templates = listOf(
            "", "{", "}", "}{", "{}", "{{value}}", "{a{symptom}", "{foo}{unit}", "x{value", "{value}",
            "{symptom}: {pollen}, {value} {unit}", "{symptom}{symptom}", "{ value}", "{VALUE}", "end {unit}"
        )
        val values = mapOf("symptom" to "S {pollen}", "pollen" to "P", "value" to "", "unit" to "u}")
        val regex = Regex("\\{(symptom|pollen|value|unit)\\}")
        templates.forEach { template ->
            assertEquals(
                template,
                regex.replace(template) { values.getValue(it.groupValues[1]) },
                fillPlaceholders(template) { values[it] }
            )
        }
    }

    private fun freshFormat(value: Float, lang: AppLanguage): String =
        NumberFormat.getNumberInstance(localeFor(lang)).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 1
            isGroupingUsed = false
        }.format(value.toDouble())

    private fun localeFor(lang: AppLanguage): Locale =
        if (lang == AppLanguage.ET) Locale.forLanguageTag("et-EE") else Locale.ENGLISH

    private fun regexAccessibilityText(symptomName: String, pollenValue: PollenValueSummary, lang: AppLanguage): String {
        val countBreakdown = AppStrings.getPlural("analysis.count_with_breakdown", pollenValue.totalCount, lang)
            .replace("{total}", pollenValue.totalCount.toString())
            .replace("{medicated}", pollenValue.medicatedCount.toString())
            .replace("{nonMedicated}", pollenValue.nonMedicatedCount.toString())
        val exposureInfo = AppStrings.getPlural("analysis.exposure_info", pollenValue.exposedCount, lang)
            .replace("{exposed}", pollenValue.exposedCount.toString())
        val replacements = mapOf(
            "symptom" to symptomName,
            "pollen" to pollenValue.indicator.displayName(lang),
            "value" to freshFormat(pollenValue.averageValue, lang),
            "unit" to AppStrings.get("season.unit", lang)
        )
        val base = Regex("\\{(symptom|pollen|value|unit)\\}").replace(
            AppStrings.get("analysis.symptom_pollen.accessibility", lang)
        ) { match -> replacements.getValue(match.groupValues[1]) }
        return "$base ($countBreakdown, $exposureInfo)"
    }
}
