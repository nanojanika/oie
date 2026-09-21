package ee.nano.domain.usecase

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonExportBlock
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportCsvLocationTest {

    private val useCase = ExportCsvUseCase()

    private fun input(
        people: List<PersonExportBlock>,
        start: String,
        end: String
    ) = ExportInput(
        measurements = emptyList(),
        selectedIndicatorIds = emptySet(),
        symptomMarkedDates = emptySet(),
        symptomSeverityByDate = emptyMap(),
        medicationPeriods = emptyList(),
        people = people,
        dateRange = DateRange.of(start, end),
        stationName = "Tallinn"
    )

    private fun splitRow(line: String): List<String> {
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"'); i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> { cells.add(current.toString()); current.clear() }
                else -> current.append(c)
            }
            i++
        }
        cells.add(current.toString())
        return cells
    }

    @Test
    fun `each person's location cell names that person's own city`() {
        val date = "2026-07-20"
        val anna = PersonExportBlock(
            displayName = "Anna",
            symptomMarkedDates = setOf(date),
            stationIdsByDate = mapOf(date to setOf(OieStation.TALLINN.id))
        )
        val mari = PersonExportBlock(
            displayName = "Mari",
            symptomMarkedDates = setOf(date),
            stationIdsByDate = mapOf(date to setOf(OieStation.TARTU.id))
        )

        val csv = useCase(input(listOf(anna, mari), date, date), AppLanguage.EN)
        val header = splitRow(csv.lineSequence().first())
        val row = splitRow(csv.lineSequence().drop(1).first())

        val annaCell = row[header.indexOf("Anna - Location")]
        val mariCell = row[header.indexOf("Mari - Location")]

        assertEquals("Tallinn", annaCell)
        assertEquals("Tartu", mariCell)
    }

    @Test
    fun `two cities on one date for one person are both reported, sorted and joined`() {
        val date = "2026-07-20"
        val person = PersonExportBlock(
            displayName = "Anna",
            symptomMarkedDates = setOf(date),
            stationIdsByDate = mapOf(date to setOf(OieStation.TARTU.id, OieStation.TALLINN.id))
        )

        val csv = useCase(input(listOf(person), date, date), AppLanguage.EN)
        val header = splitRow(csv.lineSequence().first())
        val row = splitRow(csv.lineSequence().drop(1).first())

        assertEquals("Tallinn; Tartu", row[header.indexOf("Anna - Location")])
        assertTrue(
            "a multi-city cell must be quoted",
            csv.lineSequence().drop(1).first().contains("\"Tallinn; Tartu\"")
        )
    }

    @Test
    fun `location varies across rows when a dataset spans two cities`() {
        val first = "2026-07-20"
        val second = "2026-07-21"
        val person = PersonExportBlock(
            displayName = "Anna",
            symptomMarkedDates = setOf(first, second),
            stationIdsByDate = mapOf(
                first to setOf(OieStation.TALLINN.id),
                second to setOf(OieStation.PARNU.id)
            )
        )

        val csv = useCase(input(listOf(person), first, second), AppLanguage.EN)
        val header = splitRow(csv.lineSequence().first())
        val index = header.indexOf("Anna - Location")
        val values = csv.lineSequence().drop(1).filter { it.isNotBlank() }.map { splitRow(it)[index] }.toList()

        assertEquals(listOf("Tallinn", "Pärnu"), values)
    }

    @Test
    fun `a date with no record yields an empty location cell`() {
        val withRecord = "2026-07-20"
        val without = "2026-07-21"
        val person = PersonExportBlock(
            displayName = "Anna",
            symptomMarkedDates = setOf(withRecord),
            stationIdsByDate = mapOf(withRecord to setOf(OieStation.TALLINN.id))
        )

        val csv = useCase(input(listOf(person), withRecord, without), AppLanguage.EN)
        val header = splitRow(csv.lineSequence().first())
        val index = header.indexOf("Anna - Location")
        val dateIndex = header.indexOf("Date")
        val emptyRow = splitRow(csv.lineSequence().drop(2).first())

        assertEquals("2026-07-21 must be the row under inspection", "21.07.2026", emptyRow[dateIndex])
        assertEquals("", emptyRow[index])
        assertEquals("Tallinn", splitRow(csv.lineSequence().drop(1).first())[index])
    }

    @Test
    fun `header and data rows stay the same length for one and three people`() {
        val date = "2026-07-20"
        listOf(1, 3).forEach { count ->
            val people = (1..count).map { n ->
                PersonExportBlock(
                    displayName = "Person$n",
                    symptomMarkedDates = setOf(date),
                    stationIdsByDate = mapOf(date to setOf(OieStation.TALLINN.id))
                )
            }
            val csv = useCase(input(people, date, date), AppLanguage.EN)
            val header = splitRow(csv.lineSequence().first())
            val row = splitRow(csv.lineSequence().drop(1).first())
            assertEquals("column count mismatch for $count people", header.size, row.size)
        }
    }
}
