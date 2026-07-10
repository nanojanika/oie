package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Test

class OieForecastLocationTest {

    @Test
    fun `forecast locations use canonical lowercase ascii ids`() {
        assertEquals(
            listOf("estonia:tallinn", "estonia:tartu", "estonia:parnu", "estonia:johvi", "estonia:kuressaare"),
            OieForecastLocation.entries.map { it.locationId }
        )
    }

    @Test
    fun `measured stations map one way to forecast locations`() {
        assertEquals(OieForecastLocation.TALLINN, OieForecastLocation.fromStation(OieStation.TALLINN))
        assertEquals(OieForecastLocation.TARTU, OieForecastLocation.fromStation(OieStation.TARTU))
        assertEquals(OieForecastLocation.PARNU, OieForecastLocation.fromStation(OieStation.PARNU))
        assertEquals(OieForecastLocation.JOHVI, OieForecastLocation.fromStation(OieStation.JOHVI))
        assertEquals(OieForecastLocation.KURESSAARE, OieForecastLocation.fromStation(OieStation.KURESSAARE))
    }
}
