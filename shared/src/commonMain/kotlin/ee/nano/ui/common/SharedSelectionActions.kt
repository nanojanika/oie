package ee.nano.ui.common

import androidx.compose.runtime.Stable
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation

@Stable
interface SharedSelectionActions {
    fun selectPerson(uid: String?)
    fun selectPreset(preset: DateRangePreset)
    fun setRange(start: String, end: String, useCustom: Boolean)
    fun selectStation(station: PollenStation)
    fun toggleShowSymptoms()
    fun toggleMonitoredSymptom(symptomId: Long)
    fun clearMonitoredSymptoms()
    fun toggleMedicationCourse(courseId: Long)
    fun showEveryMedicationCourse()
}

object NoSharedSelection : SharedSelectionActions {
    override fun selectPerson(uid: String?) = Unit
    override fun selectPreset(preset: DateRangePreset) = Unit
    override fun setRange(start: String, end: String, useCustom: Boolean) = Unit
    override fun selectStation(station: PollenStation) = Unit
    override fun toggleShowSymptoms() = Unit
    override fun toggleMonitoredSymptom(symptomId: Long) = Unit
    override fun clearMonitoredSymptoms() = Unit
    override fun toggleMedicationCourse(courseId: Long) = Unit
    override fun showEveryMedicationCourse() = Unit
}
