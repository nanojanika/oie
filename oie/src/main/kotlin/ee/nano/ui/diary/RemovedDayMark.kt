package ee.nano.ui.diary

import ee.nano.domain.model.SymptomMark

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
