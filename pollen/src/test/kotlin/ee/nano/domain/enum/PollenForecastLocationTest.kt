package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Test

class PollenForecastLocationTest {

    @Test
    fun `forecast locations use canonical lowercase ascii ids`() {
        assertEquals(
            listOf("tallinn", "tartu", "parnu", "johvi", "kuressaare"),
            PollenForecastLocation.entries.map { it.locationId }
        )
    }

    @Test
    fun `measured stations map one way to forecast locations`() {
        assertEquals(PollenForecastLocation.TALLINN, PollenForecastLocation.fromStation(PollenStation.TALLINN))
        assertEquals(PollenForecastLocation.TARTU, PollenForecastLocation.fromStation(PollenStation.TARTU))
        assertEquals(PollenForecastLocation.PARNU, PollenForecastLocation.fromStation(PollenStation.PARNU))
        assertEquals(PollenForecastLocation.JOHVI, PollenForecastLocation.fromStation(PollenStation.JOHVI))
        assertEquals(PollenForecastLocation.KURESSAARE, PollenForecastLocation.fromStation(PollenStation.KURESSAARE))
    }
}
