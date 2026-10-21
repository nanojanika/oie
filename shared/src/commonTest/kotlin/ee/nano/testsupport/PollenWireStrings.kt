package ee.nano.testsupport

internal const val OHUSEIRE_WIRE_URL =
    "https://www.ohuseire.ee/api/monitoring/et?indicators=44%2C47%2C48%2C49%2C51%2C57%2C59%2C62&range=01.06.2026%2C02.06.2026&resolution=*&stations=25&type=POLLEN"

internal const val OPEN_METEO_WIRE_URL =
    "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=59.437&longitude=24.7536&hourly=alder_pollen%2Cbirch_pollen%2Cgrass_pollen%2Cmugwort_pollen&domains=cams_europe&timezone=Europe%2FTallinn&timeformat=unixtime&forecast_days=4&past_days=14"

internal fun wireQuery(url: String): String = url.substringAfter('?')

internal fun assertSameBytes(expected: String, actual: String, what: String) {
    if (expected == actual) return
    val offset = expected.indices.firstOrNull { it >= actual.length || expected[it] != actual[it] } ?: expected.length
    throw AssertionError("$what differs from pollen's at byte $offset:\nexpected: $expected\nactual:   $actual")
}
