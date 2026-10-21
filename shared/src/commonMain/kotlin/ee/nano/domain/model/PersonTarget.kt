package ee.nano.domain.model

sealed interface PersonTarget {
    data object Self : PersonTarget
    data class LinkedChild(val uid: String) : PersonTarget
    data class ManagedDependent(val id: String) : PersonTarget
}
