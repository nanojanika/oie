package ee.nano.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.NavSection
import ee.nano.domain.enum.NavSection.DIARY
import ee.nano.domain.enum.NavSection.SETTINGS

sealed interface LaunchNavigation {

    data class DiaryMedication(
        val targetUid: String?,
        val entryId: Long,
        val entryIdIsRemote: Boolean = false
    ) : LaunchNavigation {
        fun courseId(): Long? = entryId.takeIf { it >= 0 }
    }

    data object Settings : LaunchNavigation
}

internal data class LaunchTarget(
    val section: NavSection,
    val diarySubTab: DiarySubTab? = null,
    val selectsPerson: Boolean = false,
    val personUid: String? = null
)

internal fun LaunchNavigation.target(): LaunchTarget = when (this) {
    is LaunchNavigation.DiaryMedication -> LaunchTarget(
        section       = DIARY,
        diarySubTab   = DiarySubTab.MEDICATION,
        selectsPerson = true,
        personUid     = targetUid
    )
    LaunchNavigation.Settings -> LaunchTarget(section = SETTINGS)
}

@Composable
fun LaunchNavigationEffect(
    request: LaunchNavigation?,
    onHandled: (LaunchNavigation) -> Unit,
    navigate: (LaunchNavigation) -> Unit
) {
    val currentNavigate by rememberUpdatedState(navigate)
    val currentOnHandled by rememberUpdatedState(onHandled)
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        currentNavigate(request)
        currentOnHandled(request)
    }
}
