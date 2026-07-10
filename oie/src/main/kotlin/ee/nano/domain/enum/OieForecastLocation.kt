package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

enum class OieForecastLocation(
    val locationId: String,
    val labelKey: String,
    val mappedStationId: Int
) {
    TALLINN("estonia:tallinn", "forecast.location.tallinn", 23),
    TARTU("estonia:tartu", "forecast.location.tartu", 25),
    PARNU("estonia:parnu", "forecast.location.parnu", 27),
    JOHVI("estonia:johvi", "forecast.location.johvi", 29),
    KURESSAARE("estonia:kuressaare", "forecast.location.kuressaare", 31);

    val displayName: String get() = AppStrings.get(labelKey, AppLanguage.ET)

    fun label(lang: AppLanguage): String = AppStrings.get(labelKey, lang)

    companion object {
        fun fromLocationId(locationId: String): OieForecastLocation? =
            values().firstOrNull { it.locationId == locationId }

        fun fromStation(station: OieStation): OieForecastLocation =
            values().firstOrNull { it.mappedStationId == station.id } ?: TALLINN
    }
}
