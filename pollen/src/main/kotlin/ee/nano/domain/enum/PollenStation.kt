package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class PollenStation(val id: Int, val nameEt: String, val nameEn: String = nameEt) {
    TALLINN(23, "Tallinn"),
    TARTU(25, "Tartu"),
    PARNU(27, "Pärnu"),
    JOHVI(29, "Jõhvi"),
    KURESSAARE(31, "Kuressaare");

    fun name(lang: AppLanguage): String = if (lang == AppLanguage.EN) nameEn else nameEt

    val stationId: String get() = id.toString()

    companion object {
        val DEFAULT = TALLINN

        fun fromId(id: Int): PollenStation? = entries.find { it.id == id }

        fun fromIdOrDefault(id: Int): PollenStation = fromId(id) ?: DEFAULT
    }
}
