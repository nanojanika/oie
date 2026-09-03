package ee.nano.domain.model

import java.time.LocalTime

object MedicationReminderTime {
    const val DEFAULT = "08:00"

    private val pattern = Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")

    fun isValid(value: String): Boolean = pattern.matches(value)

    fun parseOrNull(value: String): LocalTime? =
        value.takeIf(::isValid)?.let { LocalTime.of(it.substring(0, 2).toInt(), it.substring(3, 5).toInt()) }

    fun normalize(value: String?): String = value?.takeIf(::isValid) ?: DEFAULT
}
