package ee.nano.ui.common

import androidx.compose.ui.graphics.Color
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PollenDataPoint
import ee.nano.ui.analysis.ChartSeries
import ee.nano.ui.diary.CalendarDay
import ee.nano.ui.diary.MedicationDayInfo
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class A11yDescriptionsTest {

    private fun med(name: String, status: MedicationStatus = MedicationStatus.ACTIVE, isCustom: Boolean = false) =
        MedicationDayInfo(entryId = 1, category = MedicationCategory.ANTIHISTAMINE, status = status, name = name, isCustom = isCustom)

    @Test
    fun `day cell and sparkline read a custom medication as typed and translate a predefined one`() {
        val day = CalendarDay(
            dateStr = "2026-05-28",
            dayNum = 28,
            activeMedications = listOf(
                med("Loratadiiin (Claritin)"),
                med("Loratadiiin (Claritin)", status = MedicationStatus.PLANNED, isCustom = true)
            )
        )
        val description = calendarDayDescription(day, AppLanguage.EN, isMarked = false)
        assertEquals(true, description.contains("Loratadine (Claritin)"))
        assertEquals(true, description.contains("Loratadiiin (Claritin)"))

        val points = listOf(PollenDataPoint("2026-05-01", 1f), PollenDataPoint("2026-05-02", 2f))
        fun period(isCustom: Boolean) = MedicationPeriodDisplay(
            "Loratadiiin (Claritin)",
            MedicationCategory.ANTIHISTAMINE,
            "2026-05-01",
            null,
            MedicationStatus.ACTIVE,
            isCustom = isCustom
        )
        assertEquals(
            "Pollen chart, 2 days: lowest 1, highest 2, latest 2 particles/m³, medications: Loratadine (Claritin), Loratadiiin (Claritin)",
            sparklineDescription(points, emptySet(), AppLanguage.EN, medicationPeriods = listOf(period(false), period(true)))
        )
    }

    @Test
    fun `marked day today with high pollen and a medication reads as one estonian sentence`() {
        val day = CalendarDay(
            dateStr = "2026-05-28",
            dayNum = 28,
            pollenMaxSeverity = PollenSeverity.HIGH,
            isToday = true,
            activeMedications = listOf(med("Zyrtec"))
        )
        assertEquals(
            "28. mai 2026, Täna, Päevamärge, Kõrge õietolm, Aktiivne ravim: Zyrtec",
            calendarDayDescription(day, AppLanguage.ET, isMarked = true)
        )
    }

    @Test
    fun `allergia day names the diary entry and keeps the emoji shown in the cell`() {
        val day = CalendarDay(dateStr = "2026-05-28", dayNum = 28, pollenMaxSeverity = PollenSeverity.LOW)
        assertEquals(
            "28 May 2026, Low pollen, Diary entry, 🤧 😷",
            calendarDayDescription(
                day,
                AppLanguage.EN,
                hasDiaryEntry = true,
                symptomIcons = listOf("🤧", "😷", "🤧")
            )
        )
    }

    @Test
    fun `planned medications are named apart from active ones`() {
        val day = CalendarDay(
            dateStr = "2026-05-28",
            dayNum = 28,
            activeMedications = listOf(med("Zyrtec"), med("Nasonex", MedicationStatus.PLANNED))
        )
        assertEquals(
            "28. mai 2026, Aktiivne ravim: Zyrtec, Ravim (planeeritud): Nasonex",
            calendarDayDescription(day, AppLanguage.ET)
        )
    }

    @Test
    fun `marked day in english reads the legend's marked-day label`() {
        val day = CalendarDay(dateStr = "2026-05-28", dayNum = 28, pollenMaxSeverity = PollenSeverity.MODERATE, isToday = true)
        assertEquals(
            "28 May 2026, Today, Marked day, Moderate pollen",
            calendarDayDescription(day, AppLanguage.EN, isMarked = true)
        )
    }

    @Test
    fun `a finished course is not read as active`() {
        val day = CalendarDay(
            dateStr = "2026-05-28",
            dayNum = 28,
            activeMedications = listOf(med("Nasonex", MedicationStatus.PLANNED), med("Zyrtec", MedicationStatus.COMPLETED), med("Aerius"))
        )
        assertEquals(
            "28 May 2026, Active medication: Aerius, Medications: Zyrtec, Medication (planned): Nasonex",
            calendarDayDescription(day, AppLanguage.EN)
        )
    }

    @Test
    fun `sparkline summarises measured points and ignores a forecast tail`() {
        val points = listOf(
            PollenDataPoint("2026-05-01", 5f), PollenDataPoint("2026-05-02", 7f),
            PollenDataPoint("2026-05-03", 300f, isForecast = true)
        )
        assertEquals(
            "Pollen chart, 2 days: lowest 5, highest 7, latest 7 particles/m³",
            sparklineDescription(points, emptySet(), AppLanguage.EN)
        )
    }

    @Test
    fun `analysis chart says when a peak is forecast and ignores points outside the period`() {
        val series = listOf(
            ChartSeries(
                null,
                "Total",
                listOf("2026-04-20" to 500f, "2026-05-01" to 1f, "2026-05-02" to 9f),
                Color.Gray,
                forecastDates = setOf("2026-05-02")
            )
        )
        assertEquals(
            "Pollen chart 1 May 2026 – 2 May 2026. Vertical axis: pollen concentration, particles/m³. " +
                "Total: highest 9 (2 May 2026), forecast. Marked days: 1, highest symptom feeling 5/5",
            analysisChartDescription(
                series,
                listOf("2026-05-01", "2026-05-02"),
                markedDates = setOf("2026-05-01"),
                symptomSeverityByDate = mapOf("2026-05-02" to 5),
                showSymptoms = true,
                lang = AppLanguage.EN
            )
        )
    }

    @Test
    fun `plain day reads only its date`() {
        assertEquals("3 May 2026", calendarDayDescription(CalendarDay(dateStr = "2026-05-03", dayNum = 3), AppLanguage.EN))
    }

    @Test
    fun `sparkline summary gives days, lowest, highest, latest and marked days`() {
        val points = (1..14).map { d ->
            PollenDataPoint(
                "2026-05-%02d".format(d),
                when (d) {
                    3 -> 3f
                    7 -> 120f
                    14 -> 45f
                    else -> 10f
                }
            )
        }
        assertEquals(
            "Õietolmu graafik, 14 päeva: vähim 3, suurim 120, viimane 45 tk/m³",
            sparklineDescription(points, emptySet(), AppLanguage.ET)
        )
        assertEquals(
            "Pollen chart, 14 days: lowest 3, highest 120, latest 45 particles/m³, marked days: 2",
            sparklineDescription(points, setOf("2026-05-02", "2026-05-09", "2026-06-01"), AppLanguage.EN)
        )
    }

    @Test
    fun `sparkline keeps one decimal for fractional values`() {
        val points = listOf(PollenDataPoint("2026-05-01", 0.5f), PollenDataPoint("2026-05-02", 2f))
        assertEquals(
            "Pollen chart, 2 days: lowest 0.5, highest 2, latest 2 particles/m³",
            sparklineDescription(points, emptySet(), AppLanguage.EN)
        )
    }

    @Test
    fun `analysis chart summary lists the period, each series peak and the symptom overlay`() {
        val series = listOf(
            ChartSeries(PollenIndicator.entries.first(), "Kask", listOf("2026-05-01" to 10f, "2026-05-02" to 88f, "2026-05-03" to 40f), Color.Green),
            ChartSeries(null, "Kokku", listOf("2026-05-01" to 12f, "2026-05-03" to Float.NaN), Color.Gray)
        )
        val dates = listOf("2026-05-01", "2026-05-02", "2026-05-03")
        assertEquals(
            "Õietolmu graafik 1. mai 2026 – 3. mai 2026. Püsttelg: õietolmu kontsentratsioon, tk/m³. " +
                "Kask: suurim 88 (2. mai 2026). " +
                "Kokku: suurim 12 (1. mai 2026). Märgitud päevi: 1, suurim sümptomi tunne 4/5",
            analysisChartDescription(
                series,
                dates,
                markedDates = setOf("2026-05-02", "2026-04-30"),
                symptomSeverityByDate = mapOf("2026-05-01" to 2, "2026-05-03" to 4, "2026-04-30" to 5, "2026-05-02" to 7),
                showSymptoms = true,
                lang = AppLanguage.ET
            )
        )
    }

    @Test
    fun `analysis chart summary leaves the symptom overlay out when it is hidden`() {
        val series = listOf(ChartSeries(null, "Total", listOf("2026-05-01" to 1f, "2026-05-02" to 2f), Color.Gray))
        assertEquals(
            "Pollen chart 1 May 2026 – 2 May 2026. Vertical axis: pollen concentration, particles/m³. Total: highest 2 (2 May 2026)",
            analysisChartDescription(
                series,
                listOf("2026-05-01", "2026-05-02"),
                markedDates = setOf("2026-05-01"),
                symptomSeverityByDate = mapOf("2026-05-01" to 3),
                showSymptoms = false,
                lang = AppLanguage.EN
            )
        )
    }

    @Test
    fun `sparkline names symptom days and the medications its bands show`() {
        val points = listOf(
            PollenDataPoint("2026-05-01", 5f), PollenDataPoint("2026-05-03", 7f), PollenDataPoint("2026-05-05", 9f)
        )
        val periods = listOf(
            MedicationPeriodDisplay("Cetirizine", MedicationCategory.ANTIHISTAMINE, "2026-05-03", "2026-05-04", MedicationStatus.ACTIVE, isCustom = false),
            MedicationPeriodDisplay("Cetirizine", MedicationCategory.ANTIHISTAMINE, "2026-05-05", null, MedicationStatus.ACTIVE, isCustom = false),
            MedicationPeriodDisplay("Avamys", MedicationCategory.ANTIHISTAMINE, "2026-05-02", "2026-05-02", MedicationStatus.COMPLETED, isCustom = false),
            MedicationPeriodDisplay("Zyrtec", MedicationCategory.ANTIHISTAMINE, "2026-06-01", null, MedicationStatus.PLANNED, isCustom = false)
        )
        assertEquals(
            "Pollen chart, 3 days: lowest 5, highest 9, latest 9 particles/m³, marked days: 2, " +
                "symptom days: 2, medications: Cetirizine",
            sparklineDescription(
                points,
                markedDates = setOf("2026-05-02", "2026-05-05", "2026-04-30"),
                lang = AppLanguage.EN,
                symptomsByDate = mapOf(
                    "2026-05-01" to listOf("🤧 Aevastamine"),
                    "2026-05-04" to listOf("👁️ Silmad"),
                    "2026-05-03" to emptyList(),
                    "2026-05-09" to listOf("🤧 Aevastamine")
                ),
                medicationPeriods = periods
            )
        )
    }

    @Test
    fun `sparkline overlays read in estonian`() {
        val points = listOf(PollenDataPoint("2026-05-01", 1f), PollenDataPoint("2026-05-02", 2f))
        assertEquals(
            "Õietolmu graafik, 2 päeva: vähim 1, suurim 2, viimane 2 tk/m³, sümptomiga päevi: 1, ravimid: Cetirizine",
            sparklineDescription(
                points,
                emptySet(),
                AppLanguage.ET,
                symptomsByDate = mapOf("2026-05-02" to listOf("🤧 Aevastamine")),
                medicationPeriods = listOf(
                    MedicationPeriodDisplay("Cetirizine", MedicationCategory.ANTIHISTAMINE, "2026-05-01", null, MedicationStatus.ACTIVE, isCustom = false)
                )
            )
        )
    }
}
