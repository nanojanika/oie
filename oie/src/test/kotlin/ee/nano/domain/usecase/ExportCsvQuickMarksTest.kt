package ee.nano.domain.usecase

import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.QuickMark
import ee.nano.ui.analysis.quickMarkLabelsByDate
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportCsvQuickMarksTest {

    private val useCase = ExportCsvUseCase()

    private fun csv(person: PersonExportBlock, date: String, lang: AppLanguage = AppLanguage.ET): Pair<List<String>, List<String>> {
        val lines = useCase(
            ExportInput(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                symptomMarkedDates = emptySet(),
                symptomSeverityByDate = emptyMap(),
                medicationPeriods = emptyList(),
                people = listOf(person),
                dateRange = DateRange.of(date, date),
                stationName = "Tallinn"
            ),
            lang
        ).trim().lines()
        return splitRow(lines[0]) to splitRow(lines[1])
    }

    private fun splitRow(line: String): List<String> {
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> { current.append('"'); i++ }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> { cells.add(current.toString()); current.clear() }
                else -> current.append(c)
            }
            i++
        }
        cells.add(current.toString())
        return cells
    }

    private fun cell(header: List<String>, row: List<String>, suffix: String) =
        row[header.indexOfFirst { it.endsWith(suffix) }]

    @Test
    fun `quick marks get their own column after allergens, in time-of-day order`() {
        val date = "2026-05-03"
        val labels = quickMarkLabelsByDate(
            listOf(
                QuickMark(id = 2, date = date, timeSlot = TimeSlot.HOURLY, hour = 14, icon = "😴", createdAt = 1),
                QuickMark(id = 1, date = date, timeSlot = TimeSlot.MORNING, icon = "🤧", createdAt = 2)
            ),
            AppLanguage.ET
        )
        val (header, row) = csv(PersonExportBlock(displayName = "Mari", quickMarksByDate = labels), date)

        val allergens = header.indexOfFirst { it.endsWith("Allergeenid") }
        assertEquals("Mari - Kiirmärgised", header[allergens + 1])
        assertEquals("🤧 Hommik; 😴 14:00", row[allergens + 1])
    }

    @Test
    fun `english labels use the english time of day`() {
        val labels = quickMarkLabelsByDate(
            listOf(QuickMark(date = "2026-05-03", timeSlot = TimeSlot.EVENING, icon = "🤧")),
            AppLanguage.EN
        )
        assertEquals(mapOf("2026-05-03" to listOf("🤧 Evening")), labels)
    }

    @Test
    fun `a day with only a quick mark still shows the mark and its location`() {
        val date = "2026-05-03"
        val person = PersonExportBlock(
            displayName = "Mari",
            quickMarksByDate = mapOf(date to listOf("🤧 Kogu päev")),
            stationIdsByDate = mapOf(date to setOf(OieStation.TARTU.id))
        )
        val (header, row) = csv(person, date)

        assertEquals("🤧 Kogu päev", cell(header, row, "Kiirmärgised"))
        assertEquals("Tartu", cell(header, row, "Asukoht"))
    }

    @Test
    fun `several cities on one date sort by estonian collation`() {
        val date = "2026-05-03"
        val person = PersonExportBlock(
            displayName = "Mari",
            quickMarksByDate = mapOf(date to listOf("🤧 Kogu päev")),
            stationIdsByDate = mapOf(date to setOf(OieStation.TARTU.id, OieStation.PARNU.id, OieStation.JOHVI.id))
        )
        val (header, row) = csv(person, date)

        assertEquals("Jõhvi; Pärnu; Tartu", cell(header, row, "Asukoht"))
    }

    @Test
    fun `an hourly mark sorts among the named slots by its hour`() {
        val date = "2026-05-03"
        val labels = quickMarkLabelsByDate(
            listOf(
                QuickMark(id = 1, date = date, timeSlot = TimeSlot.EVENING, icon = "🤧", createdAt = 1),
                QuickMark(id = 2, date = date, timeSlot = TimeSlot.HOURLY, hour = 8, icon = "😴", createdAt = 2),
                QuickMark(id = 3, date = date, timeSlot = TimeSlot.FULL_DAY, icon = "🤒", createdAt = 3),
                QuickMark(id = 4, date = date, timeSlot = TimeSlot.HOURLY, hour = 99, icon = "👀", createdAt = 4)
            ),
            AppLanguage.ET
        )
        assertEquals(listOf("🤒 Kogu päev", "😴 08:00", "🤧 Õhtu", "👀 Tund"), labels.getValue(date))
    }

    @Test
    fun `user text that starts like a formula is neutralised`() {
        val date = "2026-05-03"
        val person = PersonExportBlock(displayName = "Mari", quickMarksByDate = mapOf(date to listOf("=HYPERLINK(1) Hommik")))
        val (header, row) = csv(person, date)

        assertEquals("'=HYPERLINK(1) Hommik", cell(header, row, "Kiirmärgised"))
    }

    @Test
    fun `an unknown station id and Tallinn are one city in the location cell`() {
        val date = "2026-05-03"
        val person = PersonExportBlock(
            displayName = "Mari",
            quickMarksByDate = mapOf(date to listOf("🤧 Kogu päev")),
            stationIdsByDate = mapOf(date to setOf(OieStation.TALLINN.id, 999))
        )
        val (header, row) = csv(person, date)

        assertEquals("Tallinn", cell(header, row, "Asukoht"))
    }
}
