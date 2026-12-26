package ee.nano.ui.settings

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.StudyVariant
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.UserProfile
import ee.nano.sync.PairingStatus
import ee.nano.util.AppLanguage

data class SettingsScreenState(
    val profile: UserProfile = UserProfile(),
    val isFirebaseAvailable: Boolean = false,
    val lastError: String? = null,
    val roleChangeRequests: List<RoleChangeRequest> = emptyList(),
    val accountDeletionRequests: List<AccountDeletionRequest> = emptyList(),
    val pairingCode: String? = null,
    val pairingStatus: PairingStatus = PairingStatus.IDLE,
    val linkedChildren: List<LinkedChild> = emptyList(),
    val linkedParents: List<LinkedParent> = emptyList(),
    val dependents: List<DependentPerson> = emptyList(),
    val deletingDependentIds: Set<String> = emptySet(),
    val childrenWithData: Set<String> = emptySet(),
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val studyVariant: StudyVariant = StudyVariant.A
)

sealed interface SettingsEvent {
    data object EditProfile : SettingsEvent
    data class StartViewChanged(val view: StartView) : SettingsEvent
    data class DiaryTabChanged(val tab: DiarySubTab) : SettingsEvent
    data class ThemeModeChanged(val mode: ThemeMode) : SettingsEvent
    data class LanguageChanged(val language: AppLanguage) : SettingsEvent
    data class ApproveRoleChange(val childUid: String) : SettingsEvent
    data class DenyRoleChange(val childUid: String) : SettingsEvent
    data class ApproveAccountDeletion(val childUid: String) : SettingsEvent
    data class DenyAccountDeletion(val childUid: String) : SettingsEvent
    data object GeneratePairingCode : SettingsEvent
    data class UnlinkChild(val uid: String) : SettingsEvent
    data class CreateDependent(val nickname: String, val avatar: String) : SettingsEvent
    data class UpdateDependent(val id: String, val nickname: String, val avatar: String) : SettingsEvent
    data class DeleteDependent(val id: String) : SettingsEvent
    data object ClearLastError : SettingsEvent
    data class StudyVariantChanged(val variant: StudyVariant) : SettingsEvent
}

internal val SettingsEvent.changesAccount: Boolean
    get() = when (this) {
        is SettingsEvent.ApproveRoleChange, is SettingsEvent.DenyRoleChange, is SettingsEvent.ApproveAccountDeletion,
        is SettingsEvent.DenyAccountDeletion, SettingsEvent.GeneratePairingCode, is SettingsEvent.UnlinkChild,
        is SettingsEvent.CreateDependent, is SettingsEvent.UpdateDependent, is SettingsEvent.DeleteDependent -> true
        SettingsEvent.EditProfile, is SettingsEvent.StartViewChanged, is SettingsEvent.DiaryTabChanged, is SettingsEvent.ThemeModeChanged,
        is SettingsEvent.LanguageChanged, SettingsEvent.ClearLastError, is SettingsEvent.StudyVariantChanged -> false
    }

class ChildLinkCalls(
    val preview: suspend (code: String) -> ChildLinkPreview?,
    val linkAndWait: suspend (code: String, allowExistingUpdate: Boolean) -> LinkedChild?
) {
    companion object {
        val NONE = ChildLinkCalls(preview = { null }, linkAndWait = { _, _ -> null })
    }
}
