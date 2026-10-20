package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

enum class PollenForecastLocation(
    val locationId: String,
    val labelKey: String,
    val mappedStationId: Int,
    val latitude: Double,
    val longitude: Double
) {
    TALLINN("tallinn", "forecast.location.tallinn", 23, 59.4370, 24.7536),
    TARTU("tartu", "forecast.location.tartu", 25, 58.3776, 26.7290),
    PARNU("parnu", "forecast.location.parnu", 27, 58.3859, 24.4971),
    JOHVI("johvi", "forecast.location.johvi", 29, 59.3590, 27.4211),
    KURESSAARE("kuressaare", "forecast.location.kuressaare", 31, 58.2526, 22.4856);

    val displayName: String get() = AppStrings.get(labelKey, AppLanguage.ET)

    fun label(lang: AppLanguage): String = AppStrings.get(labelKey, lang)

    companion object {
        fun fromLocationId(locationId: String): PollenForecastLocation? =
            values().firstOrNull { it.locationId == locationId }

        fun fromStation(station: PollenStation): PollenForecastLocation =
            values().firstOrNull { it.mappedStationId == station.id } ?: TALLINN
    }
}
