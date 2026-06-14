package ee.nano.domain.enum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import ee.nano.util.AppLanguage

enum class NavSection(
    val labelEt: String,
    val labelEn: String,
    val filledIcon: ImageVector,
    val outlinedIcon: ImageVector
) {
    OIE("Õietolm",   "Oie",   Icons.Filled.LocalFlorist,  Icons.Outlined.LocalFlorist),
    DIARY("Päevik",     "Diary",    Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    ANALYSIS("Analüüs", "Analysis", Icons.Filled.AutoGraph,     Icons.Outlined.AutoGraph),
    SETTINGS("Seaded",  "Settings", Icons.Filled.Settings,      Icons.Outlined.Settings);

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt
}
