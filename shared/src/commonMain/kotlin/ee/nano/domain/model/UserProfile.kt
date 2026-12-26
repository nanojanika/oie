package ee.nano.domain.model

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.UserRole

data class UserProfile(
    val nickname: String = "",
    val avatar: String = "🦊",
    val role: UserRole = UserRole.CHILD,
    val firebaseUid: String? = null,
    val pairingCode: String? = null,
    val startView: StartView? = null,
    val diaryTab: DiarySubTab = DiarySubTab.DEFAULT,
    val selectedStation: Int = PollenStation.DEFAULT.id,
    val showSymptoms: Boolean = true,
    val isInactive: Boolean = false,
    val pendingDeletion: Boolean = false
) {
    val isParent: Boolean get() = role == UserRole.PARENT
    val isChild:  Boolean get() = role == UserRole.CHILD

    val isSetUp: Boolean get() = nickname.isNotBlank()

    val resolvedStartView: StartView get() = startView ?: if (isParent) StartView.POLLEN else StartView.DIARY
}

val AVATAR_OPTIONS = listOf(
    "🦊", "🐱", "🐶", "🦄", "🐸",
    "🦋", "🐞", "🦉", "🐰", "🐻",
    "🐼", "🐨"
)
