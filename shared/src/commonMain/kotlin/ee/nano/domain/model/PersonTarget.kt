package ee.nano.domain.model

sealed interface PersonTarget {
    data object Self : PersonTarget
    data class LinkedChild(val uid: String) : PersonTarget
    data class ManagedDependent(val id: String) : PersonTarget
}

internal fun PersonTarget.toSavedKey(): String = when (this) {
    PersonTarget.Self -> SAVED_SELF
    is PersonTarget.LinkedChild -> SAVED_CHILD_PREFIX + uid
    is PersonTarget.ManagedDependent -> SAVED_DEPENDENT_PREFIX + id
}

internal fun personTargetFromSavedKey(key: String?): PersonTarget? = when {
    key == null -> null
    key == SAVED_SELF -> PersonTarget.Self
    key.startsWith(SAVED_CHILD_PREFIX) -> key.removePrefix(SAVED_CHILD_PREFIX).takeIf { it.isNotBlank() }?.let { PersonTarget.LinkedChild(it) }
    key.startsWith(SAVED_DEPENDENT_PREFIX) -> key.removePrefix(SAVED_DEPENDENT_PREFIX).takeIf { it.isNotBlank() }?.let { PersonTarget.ManagedDependent(it) }
    else -> null
}

private const val SAVED_SELF = "self"
private const val SAVED_CHILD_PREFIX = "child:"
private const val SAVED_DEPENDENT_PREFIX = "dependent:"
