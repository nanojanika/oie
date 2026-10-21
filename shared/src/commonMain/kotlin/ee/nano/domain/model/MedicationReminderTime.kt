package ee.nano.domain.model

import kotlinx.datetime.LocalTime

object MedicationReminderTime {
    const val DEFAULT = "08:00"

    private val pattern = Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")

    fun isValid(value: String): Boolean = pattern.matches(value)

    fun parseOrNull(value: String): LocalTime? =
        value.takeIf(::isValid)?.let { LocalTime(it.substring(0, 2).toInt(), it.substring(3, 5).toInt()) }

    private val loosePattern = Regex("(\\d{1,2}):(\\d{1,2})")

    fun normalize(value: String?): String {
        val trimmed = value?.trim() ?: return DEFAULT
        val padded = loosePattern.matchEntire(trimmed)
            ?.destructured?.let { (h, m) -> "${h.padStart(2, '0')}:${m.padStart(2, '0')}" }
            ?: trimmed
        return padded.takeIf(::isValid) ?: DEFAULT
    }
}
