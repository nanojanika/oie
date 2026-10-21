package ee.nano.data.remote

import ee.nano.testsupport.repoFile
import kotlin.test.Test
import kotlin.test.assertFalse

class PollenMeasurementDtoSourceGuardTest {

    @Test
    fun `the domain model is not a wire type`() {
        val source = repoFile("shared/src/commonMain/kotlin/ee/nano/domain/model/PollenMeasurement.kt").readText()

        assertFalse("kotlinx.serialization" in source)
        assertFalse("@Serializable" in source)
    }
}
