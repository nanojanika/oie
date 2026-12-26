package ee.nano.ui.diary

import ee.nano.domain.model.SymptomMark
import ee.nano.ui.diary.SymptomNoteOrigin.CHILD
import ee.nano.ui.diary.SymptomNoteOrigin.REMOTE_OWN

data class RemovedDayMark(val mark: SymptomMark, val home: Home, val alongWith: List<RemovedDayMark> = emptyList()) {

    sealed interface Home {
        data class Local(val targetUid: String?) : Home
        data object OwnRemote : Home
        data class Child(val uid: String) : Home
        data class Dependent(val id: String) : Home
    }

    val personKey: String?
        get() = when (home) {
            is Home.Local -> home.targetUid
            Home.OwnRemote -> null
            is Home.Child -> home.uid
            is Home.Dependent -> home.id
        }
}

internal fun remoteMarkHome(targetUid: String?, isDependent: Boolean): RemovedDayMark.Home = when {
    targetUid == null -> RemovedDayMark.Home.OwnRemote
    isDependent -> RemovedDayMark.Home.Dependent(targetUid)
    else -> RemovedDayMark.Home.Child(targetUid)
}

internal fun dayMarkIdsAtOpen(
    origin: SymptomNoteOrigin,
    date: String,
    remoteOwnMarks: List<SymptomMark>,
    childMarks: List<SymptomMark>
): List<Long> = when (origin) {
    CHILD -> childMarks
    REMOTE_OWN -> remoteOwnMarks
    else -> emptyList()
}.filter { it.date == date }.map { it.id }.distinct()
