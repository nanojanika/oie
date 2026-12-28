package ee.nano.testsupport

import ee.nano.domain.usecase.ExportCsvUseCase
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format.DateTimeFormat
import kotlinx.datetime.format.char

internal class ExportCsv(val header: List<String>, val rows: List<List<String>>) {
    init {
        rows.forEachIndexed { i, row ->
            require(row.size == header.size) { "row $i has ${row.size} cells, header has ${header.size}: $row" }
        }
    }

    fun people(): List<String> = header.filter { it.endsWith(" - Symptom") }.map { it.removeSuffix(" - Symptom") }

    fun cell(isoDate: String, column: String): String {
        val index = header.indexOf(column)
        require(index >= 0) { "no column '$column' in $header" }
        val display = DISPLAY.format(LocalDate.parse(isoDate))
        val row = rows.single { it[0] == display }
        return row[index]
    }

    companion object {
        private val DISPLAY: DateTimeFormat<LocalDate> = LocalDate.Format {
            day()
            char('.')
            monthNumber()
            char('.')
            year()
        }

        fun parse(file: String): ExportCsv {
            val text = file.removePrefix(ExportCsvUseCase.UTF8_BOM)
            val records = mutableListOf<List<String>>()
            var cells = mutableListOf<String>()
            val cell = StringBuilder()
            var quoted = false
            var i = 0
            while (i < text.length) {
                val c = text[i]
                when {
                    quoted && c == '"' && text.getOrNull(i + 1) == '"' -> {
                        cell.append('"')
                        i++
                    }
                    c == '"' -> quoted = !quoted
                    quoted -> cell.append(c)
                    c == ',' -> {
                        cells += cell.toString()
                        cell.clear()
                    }
                    c == '\r' && text.getOrNull(i + 1) == '\n' -> Unit
                    c == '\n' -> {
                        cells += cell.toString()
                        cell.clear()
                        records += cells
                        cells = mutableListOf()
                    }
                    else -> cell.append(c)
                }
                i++
            }
            require(!quoted) { "unterminated quoted field" }
            if (cell.isNotEmpty() || cells.isNotEmpty()) {
                cells += cell.toString()
                records += cells
            }
            return ExportCsv(records.first(), records.drop(1))
        }
    }
}
