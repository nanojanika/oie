package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

enum class OieForecastLocation(
    val locationId: String,
    val labelKey: String,
    val mappedStationId: Int
) {
    TALLINN("tallinn", "forecast.location.tallinn", 23),
    TARTU("tartu", "forecast.location.tartu", 25),
    PARNU("parnu", "forecast.location.parnu", 27),
    JOHVI("johvi", "forecast.location.johvi", 29),
    KURESSAARE("kuressaare", "forecast.location.kuressaare", 31);

    val displayName: String get() = AppStrings.get(labelKey, AppLanguage.ET)

    fun label(lang: AppLanguage): String = AppStrings.get(labelKey, lang)

    companion object {
        fun fromLocationId(locationId: String): OieForecastLocation? =
            values().firstOrNull { it.locationId == locationId }

        fun fromStation(station: OieStation): OieForecastLocation =
            values().firstOrNull { it.mappedStationId == station.id } ?: TALLINN
    }
}
