package ee.nano.quality

internal data class Allowed(val file: String, val ref: String, val removedBy: String)

private const val MAIN = "oie/src/main/kotlin/ee/nano"

private fun allowed(file: String, ref: String, removedBy: String) = Allowed("$MAIN/$file", ref, removedBy)

internal val layeringAllowlist: List<Allowed> = listOf(
    allowed("ui/analysis/AnalysisDataViewModel.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "11.5"),
    allowed("ui/analysis/CorrelationSectionContent.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "11.5"),
    allowed("ui/analysis/CorrelationViewModel.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "11.5"),
    allowed("ui/analysis/SyncedSymptomCatalogue.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "11.5"),
    allowed("ui/diary/ActiveRemoteRecords.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "11.5"),
    allowed("ui/diary/CalendarSectionContract.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "11.5"),
    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "11.5"),
    allowed("sync/SyncViewModel.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "11.5"),
    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.local.DayRecordMerge", "11.5"),
    allowed("ui/diary/SymptomMarkCalendar.kt", "ee.nano.data.local.DayRecordMerge", "11.5"),
    allowed("sync/SyncViewModel.kt", "ee.nano.data.local.DayRecordMerge", "11.5"),
    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.local.DiaryDatabase", "11.5"),

    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.local.UserProfileStore", "11.6"),
    allowed("ui/analysis/AnalysisDataViewModel.kt", "ee.nano.data.local.UserProfileStore", "11.6"),
    allowed("ui/pollen/OieViewModel.kt", "ee.nano.data.local.UserProfileStore", "11.6"),
    allowed("sync/SyncViewModel.kt", "ee.nano.data.local.UserProfileStore", "11.6"),

    allowed("ui/navigation/AppShell.kt", "ee.nano.data.local.UserProfileStore", "11.7"),
    allowed("ui/settings/SettingsSectionContent.kt", "ee.nano.data.local.UserProfileStore", "11.7"),

    allowed("ui/diary/CalendarViewModel.kt", "android.app.Application", "11.8"),

    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.remote.OieRepository", "11.9"),
    allowed("ui/analysis/AnalysisDataViewModel.kt", "ee.nano.data.remote.OieRepository", "11.9"),

    allowed("ui/pollen/OieViewModel.kt", "ee.nano.data.local.DiaryDao", "11.14"),
    allowed("ui/analysis/CorrelationViewModel.kt", "ee.nano.data.local.DiaryDao", "11.14"),
    allowed("ui/analysis/AnalysisDataViewModel.kt", "ee.nano.data.local.DiaryDao", "11.16"),
    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.local.DiaryDao", "11.17"),
    allowed("sync/SyncViewModel.kt", "ee.nano.data.local.DiaryDao", "11.17"),

    allowed("notification/ReminderSyncManager.kt", "ee.nano.data.local.DiaryDao", "11.18"),
    allowed("sync/SyncService.kt", "ee.nano.data.local.DiaryDao", "11.18"),
    allowed("notification/MedicationReminderReceiver.kt", "diaryDao()", "11.18"),
    allowed("notification/MedicationReminderScheduler.kt", "diaryDao()", "11.18"),

    allowed("sync/SyncViewModel.kt", "ee.nano.sync.SyncService", "11.24"),

    allowed("domain/enum/OieSeverity.kt", "ee.nano.ui.theme.*", "11.43"),
    allowed("domain/enum/OieSeverity.kt", "androidx.compose.ui.graphics.Color", "11.43"),

    allowed("domain/model/DependentPerson.kt", "androidx.compose.ui.graphics.Color", "kept"),
    allowed("domain/model/LinkedChild.kt", "androidx.compose.ui.graphics.Color", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.Icons", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.Air", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.AutoGraph", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.CalendarMonth", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.LocalFlorist", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.Settings", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.Air", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.AutoGraph", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.CalendarMonth", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.LocalFlorist", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.Settings", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.ui.graphics.vector.ImageVector", "kept"),
)
