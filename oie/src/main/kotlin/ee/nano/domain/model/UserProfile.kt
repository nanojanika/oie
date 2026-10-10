package ee.nano.domain.model

import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.UserRole

data class UserProfile(
    val nickname: String = "",
    val avatar: String = "🦊",
    val role: String = ROLE_CHILD,
    val firebaseUid: String? = null,
    val pairingCode: String? = null,
    val defaultTab: String = "",
    val selectedStation: Int = OieStation.DEFAULT.id,
    val showSymptoms: Boolean = true,
    val isInactive: Boolean = false,
    val pendingDeletion: Boolean = false
) {
    val isParent: Boolean get() = role == ROLE_PARENT
    val isChild:  Boolean get() = role == ROLE_CHILD

    val isSetUp: Boolean get() = nickname.isNotBlank()

    val userRole: UserRole get() = UserRole.fromKey(role)

    val resolvedDefaultTab: String get() = when {
        defaultTab.isNotBlank() -> defaultTab
        isParent                -> DEFAULT_TAB_OIE
        else                    -> DEFAULT_TAB_SYMPTOM
    }

    companion object {
        const val ROLE_CHILD  = "child"
        const val ROLE_PARENT = "parent"

        const val DEFAULT_TAB_SYMPTOM = "symptom"
        const val DEFAULT_TAB_ALLERGY = "allergy"
        const val DEFAULT_TAB_OIE  = "oie"
    }
}

val AVATAR_OPTIONS = listOf(
    "🦊", "🐱", "🐶", "🦄", "🐸",
    "🦋", "🐞", "🦉", "🐰", "🐻",
    "🐼", "🐨"
)
