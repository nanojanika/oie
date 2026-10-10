package ee.nano.ui.navigation

import androidx.lifecycle.ViewModel
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.StateFlow

class AppViewModel(private val profiles: IUserProfileRepository) : ViewModel() {

    val profile: StateFlow<UserProfile> = profiles.profileFlow

    val language: StateFlow<AppLanguage> = profiles.languageFlow

    val themeMode: StateFlow<ThemeMode> = profiles.themeModeFlow

    fun setLanguage(lang: AppLanguage) = profiles.setLanguage(lang)

    fun setThemeMode(mode: ThemeMode) = profiles.setThemeMode(mode)

    fun setDefaultTab(tab: String) = profiles.setDefaultTab(tab)
}
