package ee.nano.ui.navigation

import androidx.lifecycle.ViewModel
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.StudyVariant
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.model.SystemMessage
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IStudyVariantRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import ee.nano.util.IClock

class AppViewModel(
    private val profiles: IUserProfileRepository,
    relationsState: RelationsState,
    private val relationCommands: RelationCommands,
    private val accountCommands: AccountCommands,
    val clock: IClock,
    studyVariants: IStudyVariantRepository,
) : ViewModel() {

    val profile: StateFlow<UserProfile> = profiles.profileFlow

    val language: StateFlow<AppLanguage> = profiles.languageFlow

    val themeMode: StateFlow<ThemeMode> = profiles.themeModeFlow

    val studyVariant: StateFlow<StudyVariant> = studyVariants.variant

    fun setLanguage(lang: AppLanguage) = profiles.setLanguage(lang)

    fun setThemeMode(mode: ThemeMode) = profiles.setThemeMode(mode)

    fun setStartView(view: StartView) = profiles.setStartView(view)

    fun setDiaryTab(tab: DiarySubTab) = profiles.setDiaryTab(tab)

    val accountDeletionRunning: StateFlow<Boolean> = accountCommands.accountDeletionRunning

    fun onForeground() = accountCommands.retryGivenUpListeners()

    val systemMessages: StateFlow<List<SystemMessage>> = relationsState.systemMessages

    private val _dismissedMessageIds = MutableStateFlow<Set<String>>(emptySet())

    val dismissedMessageIds: StateFlow<Set<String>> = _dismissedMessageIds.asStateFlow()

    fun dismissSystemMessage(id: String) {
        if (id in _dismissedMessageIds.getAndUpdate { it + id }) return
        relationCommands.deleteMessage(id)
    }
}
