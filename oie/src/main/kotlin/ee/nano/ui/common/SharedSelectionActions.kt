package ee.nano.ui.common

import androidx.compose.runtime.Stable
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation

@Stable
interface SharedSelectionActions {
    fun selectPerson(uid: String?)
    fun selectPreset(preset: DateRangePreset)
    fun setRange(start: String, end: String, useCustom: Boolean)
    fun selectStation(station: OieStation)
    fun toggleShowSymptoms()
    fun toggleMonitoredSymptom(symptomId: Long)
    fun clearMonitoredSymptoms()
}

object NoSharedSelection : SharedSelectionActions {
    override fun selectPerson(uid: String?) = Unit
    override fun selectPreset(preset: DateRangePreset) = Unit
    override fun setRange(start: String, end: String, useCustom: Boolean) = Unit
    override fun selectStation(station: OieStation) = Unit
    override fun toggleShowSymptoms() = Unit
    override fun toggleMonitoredSymptom(symptomId: Long) = Unit
    override fun clearMonitoredSymptoms() = Unit
}
