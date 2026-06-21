package ee.nano.domain.enum

enum class OieForecastLocation(
    val locationId: String,
    val displayName: String,
    val mappedStationId: Int
) {
    TALLINN("tallinn", "Tallinn", 23),
    TARTU("tartu", "Tartu", 25),
    PARNU("parnu", "Pärnu", 27),
    JOHVI("johvi", "Jõhvi", 29),
    KURESSAARE("kuressaare", "Kuressaare", 31);

    companion object {
        fun fromLocationId(locationId: String): OieForecastLocation? =
            values().firstOrNull { it.locationId == locationId }
    }
}
