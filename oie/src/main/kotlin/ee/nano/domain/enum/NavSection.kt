package ee.nano.domain.enum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

enum class NavSection(
    val labelKey: String,
    val filledIcon: ImageVector,
    val outlinedIcon: ImageVector
) {
    OIE("nav.oie", Icons.Filled.LocalFlorist, Icons.Outlined.LocalFlorist),
    DIARY("nav.diary", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    ANALYSIS("nav.analysis", Icons.Filled.AutoGraph, Icons.Outlined.AutoGraph),
    OIE_FORECAST("nav.forecast", Icons.Filled.Air, Icons.Outlined.Air),
    SETTINGS("nav.settings", Icons.Filled.Settings, Icons.Outlined.Settings);

    fun label(lang: AppLanguage): String = AppStrings.get(labelKey, lang)
}
