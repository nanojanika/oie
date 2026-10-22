package ee.nano.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import ee.nano.domain.enum.NavSection
import ee.nano.ui.theme.AppIcons

@Composable
internal fun NavSection.icon(selected: Boolean): ImageVector = when (this) {
    NavSection.POLLEN -> if (selected) AppIcons.LocalFlorist else AppIcons.LocalFloristOutlined
    NavSection.DIARY -> if (selected) AppIcons.CalendarMonth else AppIcons.CalendarMonthOutlined
    NavSection.ANALYSIS -> if (selected) AppIcons.AutoGraph else AppIcons.AutoGraphOutlined
    NavSection.POLLEN_FORECAST -> if (selected) AppIcons.Air else AppIcons.AirOutlined
    NavSection.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}
