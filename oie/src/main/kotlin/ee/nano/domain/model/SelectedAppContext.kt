package ee.nano.domain.model

import ee.nano.domain.enum.OieStation

data class SelectedAppContext(
    val activePerson: PersonTarget = PersonTarget.Self,
    val station: OieStation = OieStation.DEFAULT,
    val dateRange: DateRange = DateRange(),
    val monitoredSymptomId: Long? = null
)
