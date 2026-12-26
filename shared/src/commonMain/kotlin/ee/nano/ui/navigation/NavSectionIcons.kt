package ee.nano.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import ee.nano.domain.enum.NavSection
import ee.nano.domain.enum.NavSection.ANALYSIS
import ee.nano.domain.enum.NavSection.DIARY
import ee.nano.domain.enum.NavSection.POLLEN
import ee.nano.domain.enum.NavSection.POLLEN_FORECAST
import ee.nano.domain.enum.NavSection.SETTINGS
import ee.nano.ui.theme.AppIcons

@Composable
internal fun NavSection.icon(selected: Boolean): ImageVector = when (this) {
    POLLEN -> if (selected) AppIcons.LocalFlorist else AppIcons.LocalFloristOutlined
    DIARY -> if (selected) AppIcons.CalendarMonth else AppIcons.CalendarMonthOutlined
    ANALYSIS -> if (selected) AppIcons.AutoGraph else AppIcons.AutoGraphOutlined
    POLLEN_FORECAST -> if (selected) AppIcons.Air else AppIcons.AirOutlined
    SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}
