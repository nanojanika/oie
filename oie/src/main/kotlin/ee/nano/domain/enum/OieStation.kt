package ee.nano.domain.enum

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

enum class OieStation(val id: Int, val nameEt: String, val nameEn: String = nameEt) {
    TALLINN(23, "Tallinn"),
    TARTU(25, "Tartu"),
    PARNU(27, "Pärnu"),
    JOHVI(29, "Jõhvi"),
    KURESSAARE(31, "Kuressaare");

    fun name(lang: AppLanguage): String = if (lang == AppLanguage.EN) nameEn else nameEt

    val stationId: String get() = id.toString()

    companion object {
        val DEFAULT = TALLINN

        fun fromId(id: Int): OieStation? = entries.find { it.id == id }

        fun fromIdOrDefault(id: Int): OieStation = fromId(id) ?: DEFAULT
    }
}
