package ee.nano.ui.analysis

import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.HealthEvent
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendChartModelTest {

    private val d1 = "2026-05-01"
    private val d2 = "2026-05-02"
    private val d3 = "2026-05-03"
    private val d4 = "2026-05-04"
    private val d5 = "2026-05-05"
    private val grid = listOf(d1, d5)

    @Test
    fun `a symptom day between two chart dates carries its feeling number and position`() {
        val days = inBetweenSymptomDays(
            markedDates = setOf(d2),
            allDates = listOf(d1, d3),
            symptomSeverityByDate = mapOf(d2 to 4),
            healthEventsByDate = mapOf(d2 to HealthEvent(d2, symptomSeverity = 4))
        )
        assertEquals(listOf(InBetweenSymptomDay(d2, 0, 1, 0.5f, isMarkedDay = false, badgeFeeling = 4)), days)
    }

    @Test
    fun `the fraction follows the calendar distance to the neighbours`() {
        val day = inBetweenSymptomDays(setOf(d2), grid, mapOf(d2 to 2), emptyMap()).single()
        assertEquals(0.25f, day.fraction)
        assertEquals(0 to 1, day.leftIndex to day.rightIndex)
    }

    @Test
    fun `a marked in-between day shows its icon and no number`() {
        val day = inBetweenSymptomDays(
            setOf(d3),
            grid,
            mapOf(d3 to 5),
            mapOf(d3 to HealthEvent(d3, hasMarkedDay = true, symptomSeverity = 5))
        ).single()
        assertTrue(day.isMarkedDay)
        assertEquals(null, day.badgeFeeling)
    }

    @Test
    fun `an in-between day without a feeling has no number and an out-of-range feeling is clamped`() {
        val days = inBetweenSymptomDays(setOf(d2, d4), grid, mapOf(d4 to 9), emptyMap())
        assertEquals(listOf(d2 to null, d4 to 5), days.map { it.date to it.badgeFeeling })
    }

    @Test
    fun `days on the chart grid and outside its range are not in-between days`() {
        val days = inBetweenSymptomDays(setOf(d1, d5, "2026-04-30", "2026-05-06"), grid, emptyMap(), emptyMap())
        assertTrue(days.isEmpty())
    }

    @Test
    fun `the legend lists each allergen by name after the symptoms`() {
        val events = mapOf(
            d1 to HealthEvent(d1, symptomIds = listOf(1L), allergens = listOf(AllergenEvent("Kask", 2))),
            d2 to HealthEvent(d2, allergens = listOf(AllergenEvent("kask ", 1), AllergenEvent("Kass", 3), AllergenEvent(" ", 1)))
        )
        val entries = trendLegendHealthEntries(events, listOf(SymptomRecord(id = 1, nameEt = "Nohu", icon = "👃")), AppLanguage.ET)
        assertEquals(listOf("👃" to "Nohu", "🤧" to "Kask", "🤧" to "Kass", "🤧" to "Allergeen"), entries)
    }

    @Test
    fun `the legend keeps at most ten health entries`() {
        val allergens = (1..15).map { AllergenEvent("Allergeen %02d".format(it), 1) }
        val entries = trendLegendHealthEntries(mapOf(d1 to HealthEvent(d1, allergens = allergens)), emptyList(), AppLanguage.EN)
        assertEquals(TREND_LEGEND_HEALTH_ENTRY_LIMIT, entries.size)
        assertEquals("Allergeen 01", entries.first().second)
    }

    @Test
    fun `many symptoms leave room for the allergens in the legend`() {
        val symptoms = (1L..12L).map { SymptomRecord(id = it, nameEt = "Sümptom $it", icon = "•") }
        val events = mapOf(
            d1 to HealthEvent(d1, symptomIds = symptoms.map { it.id }, allergens = listOf(AllergenEvent("Kask", 1), AllergenEvent("Kass", 1)))
        )
        val entries = trendLegendHealthEntries(events, symptoms, AppLanguage.ET)
        assertEquals(TREND_LEGEND_HEALTH_ENTRY_LIMIT, entries.size)
        assertEquals(listOf("Kask", "Kass"), entries.takeLast(2).map { it.second })
        assertEquals(8, entries.count { it.first == "•" })
    }

    @Test
    fun `an allergen named like a symptom and an allergen without a name both stay in the legend`() {
        val events = mapOf(
            d1 to HealthEvent(d1, symptomIds = listOf(1L), allergens = listOf(AllergenEvent("nohu", 1), AllergenEvent("  ", 2)))
        )
        val entries = trendLegendHealthEntries(events, listOf(SymptomRecord(id = 1, nameEt = "Nohu", icon = "👃")), AppLanguage.ET)
        assertEquals(listOf("👃" to "Nohu", "🤧" to "nohu", "🤧" to "Allergeen"), entries)
    }

    @Test
    fun `the badge rule is shared by on-grid and in-between days`() {
        assertEquals(3, symptomDayBadgeFeeling(3, isMarkedDay = false))
        assertEquals(null, symptomDayBadgeFeeling(3, isMarkedDay = true))
        assertEquals(null, symptomDayBadgeFeeling(null, isMarkedDay = false))
        assertEquals(1, symptomDayBadgeFeeling(0, isMarkedDay = false))
    }

    @Test
    fun `a malformed in-between date is left out`() {
        assertTrue(inBetweenSymptomDays(setOf("2026-04-3x"), listOf("2026-04-28", d5), emptyMap(), emptyMap()).isEmpty())
    }

    @Test
    fun `day icons put the allergen marker first and drop duplicates`() {
        val symptoms = listOf(SymptomRecord(id = 1, nameEt = "Nohu", icon = "👃"), SymptomRecord(id = 2, nameEt = "Köha", icon = "👃"))
        val event = HealthEvent(d1, symptomIds = listOf(1L, 2L, 3L), allergens = listOf(AllergenEvent("Kask", 1), AllergenEvent("Kass", 1)))
        assertEquals(listOf("🤧+", "👃"), healthEventIcons(event, symptoms))
        val sameTwice = HealthEvent(d1, allergens = listOf(AllergenEvent("Kask", 1), AllergenEvent("kask ", 2)))
        assertEquals(listOf("🤧"), healthEventIcons(sameTwice, symptoms))
        assertEquals(listOf("🤧"), healthEventIcons(HealthEvent(d1, allergens = listOf(AllergenEvent("Kask", 1))), symptoms))
        assertTrue(healthEventIcons(null, symptoms).isEmpty())
    }

    @Test
    fun `diary symptom days without a day mark keep the marked-day item out of the legend`() {
        val diaryOnly = mapOf(
            d1 to HealthEvent(d1, symptomSeverity = 5, symptomIds = listOf(3L)),
            d2 to HealthEvent(d2, allergens = listOf(AllergenEvent("Kask", 2)))
        )
        assertFalse(trendLegendShowsMarkedDay(diaryOnly))
        assertFalse(trendLegendShowsMarkedDay(emptyMap()))
    }

    @Test
    fun `one day mark in the range puts the marked-day item in the legend`() {
        val withMark = mapOf(
            d1 to HealthEvent(d1, symptomSeverity = 5),
            d3 to HealthEvent(d3, hasMarkedDay = true)
        )
        assertTrue(trendLegendShowsMarkedDay(withMark))
    }
}
