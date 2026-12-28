package ee.nano.domain.usecase

import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonExportBlock
import ee.nano.testsupport.ExportCsv
import ee.nano.util.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportCsvAllergenColumnTest {

    private val withAllergens = PersonExportBlock(
        displayName = "Mari",
        allergensByDate = mapOf(DATE to listOf(AllergenEvent("Kask", 3)))
    )
    private val without = PersonExportBlock(displayName = "Kai", symptomsByDate = mapOf(DATE to listOf("Köha")))

    private fun export(lang: AppLanguage, vararg people: PersonExportBlock): ExportCsv = ExportCsv.parse(
        ExportCsvUseCase()(
            ExportInput(
                measurements = emptyList(),
                selectedIndicatorIds = emptySet(),
                people = people.toList(),
                dateRange = DateRange.of(DATE, "2026-05-04"),
                stationName = "Tallinn"
            ),
            lang
        )
    )

    private fun personColumns(name: String, lang: AppLanguage, allergens: Boolean): List<String> = when (lang) {
        AppLanguage.EN -> listOfNotNull(
            "Symptom",
            "Marked day",
            "Marked-day note",
            "Symptoms",
            "Allergens".takeIf { allergens },
            "Medication periods",
            "Medication taken",
            "Location"
        )
        else -> listOfNotNull(
            "Sümptom",
            "Päevamärge",
            "Päevamärke märkus",
            "Sümptomid",
            "Allergeenid".takeIf { allergens },
            "Ravimiperioodid",
            "Ravim võetud",
            "Asukoht"
        )
    }.map { "$name - $it" }

    private fun ExportCsv.personHeader(): List<String> = header.drop(FIXED_COLUMNS)

    @Test
    fun `a person with an allergen record keeps the column and its value in both languages`() {
        for ((lang, column) in COLUMN) {
            val csv = export(lang, withAllergens)
            assertEquals(personColumns("Mari", lang, allergens = true), csv.personHeader())
            assertEquals("Kask (3/5)", csv.cell(DATE, "Mari - $column"))
            assertEquals("", csv.cell("2026-05-04", "Mari - $column"))
        }
    }

    @Test
    fun `a person without allergen records has no column and the others keep their order in both languages`() {
        for (lang in COLUMN.keys) {
            val csv = export(lang, without)
            assertEquals(personColumns("Kai", lang, allergens = false), csv.personHeader())
            assertEquals("Köha", csv.cell(DATE, if (lang == AppLanguage.EN) "Kai - Symptoms" else "Kai - Sümptomid"))
        }
    }

    @Test
    fun `of two people only the one with allergen records has the column - in either order and both languages`() {
        for ((lang, column) in COLUMN) {
            val mari = personColumns("Mari", lang, allergens = true)
            val kai = personColumns("Kai", lang, allergens = false)
            val symptoms = if (lang == AppLanguage.EN) "Symptoms" else "Sümptomid"

            for ((csv, header) in listOf(
                export(lang, withAllergens, without) to mari + kai,
                export(lang, without, withAllergens) to kai + mari
            )) {
                assertEquals(header, csv.personHeader())
                assertEquals("Kask (3/5)", csv.cell(DATE, "Mari - $column"))
                assertEquals("Köha", csv.cell(DATE, "Kai - $symptoms"))
            }
        }
    }

    @Test
    fun `an allergen record outside the exported period or an empty day does not bring the column`() {
        val outside = PersonExportBlock(
            displayName = "Kai",
            allergensByDate = mapOf("2026-05-05" to listOf(AllergenEvent("Kask", 3)), DATE to emptyList())
        )
        assertEquals(personColumns("Kai", AppLanguage.EN, allergens = false), export(AppLanguage.EN, outside).personHeader())
    }

    private companion object {
        const val DATE = "2026-05-03"
        const val FIXED_COLUMNS = 3
        val COLUMN = mapOf(AppLanguage.ET to "Allergeenid", AppLanguage.EN to "Allergens")
    }
}
