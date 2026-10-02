package ee.nano.quality

internal data class Allowed(val file: String, val ref: String, val rules: Set<String>, val removedBy: String)

private const val MAIN = "oie/src/main/kotlin/ee/nano"

private fun allowed(file: String, ref: String, rules: String, removedBy: String) =
    Allowed("$MAIN/$file", ref, rules.split(' ').toSet(), removedBy)

internal val layeringAllowlist: List<Allowed> = listOf(
    allowed("ui/analysis/AnalysisDataViewModel.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "L1", "11.5"),
    allowed("ui/analysis/CorrelationSectionContent.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "L1", "11.5"),
    allowed("ui/analysis/CorrelationViewModel.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "L1", "11.5"),
    allowed("ui/analysis/SyncedSymptomCatalogue.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "L1", "11.5"),
    allowed("ui/diary/ActiveRemoteRecords.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "L1", "11.5"),
    allowed("ui/diary/CalendarSectionContract.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "L1", "11.5"),
    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "L1", "11.5"),
    allowed("sync/SyncViewModel.kt", "ee.nano.data.remote.DiaryEntryWithDetails", "L1", "11.5"),
    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.local.DayRecordMerge", "L1", "11.5"),
    allowed("ui/diary/SymptomMarkCalendar.kt", "ee.nano.data.local.DayRecordMerge", "L1", "11.5"),
    allowed("sync/SyncViewModel.kt", "ee.nano.data.local.DayRecordMerge", "L1", "11.5"),
    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.local.DiaryDatabase", "L1", "11.5"),

    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.local.UserProfileStore", "L1", "11.6"),
    allowed("ui/analysis/AnalysisDataViewModel.kt", "ee.nano.data.local.UserProfileStore", "L1 L2", "11.6"),
    allowed("ui/pollen/OieViewModel.kt", "ee.nano.data.local.UserProfileStore", "L1", "11.6"),
    allowed("sync/SyncViewModel.kt", "ee.nano.data.local.UserProfileStore", "L1 L2", "11.6"),

    allowed("ui/navigation/AppShell.kt", "ee.nano.data.local.UserProfileStore", "L1", "11.7"),
    allowed("ui/settings/SettingsSectionContent.kt", "ee.nano.data.local.UserProfileStore", "L1", "11.7"),

    allowed("ui/diary/CalendarViewModel.kt", "android.app.Application", "L1 L2", "11.8"),

    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.remote.OieRepository", "L1 L2", "11.9"),
    allowed("ui/analysis/AnalysisDataViewModel.kt", "ee.nano.data.remote.OieRepository", "L1 L2", "11.9"),

    allowed("ui/pollen/OieViewModel.kt", "ee.nano.data.local.DiaryDao", "L1 L2 L4", "11.14"),
    allowed("ui/analysis/CorrelationViewModel.kt", "ee.nano.data.local.DiaryDao", "L1 L2 L4", "11.14"),
    allowed("ui/analysis/AnalysisDataViewModel.kt", "ee.nano.data.local.DiaryDao", "L1 L2 L4", "11.16"),
    allowed("ui/diary/CalendarViewModel.kt", "ee.nano.data.local.DiaryDao", "L1 L2 L4", "11.17"),
    allowed("sync/SyncViewModel.kt", "ee.nano.data.local.DiaryDao", "L1 L2 L4", "11.17"),

    allowed("notification/ReminderSyncManager.kt", "ee.nano.data.local.DiaryDao", "L4", "11.18"),
    allowed("sync/SyncService.kt", "ee.nano.data.local.DiaryDao", "L4", "11.18"),
    allowed("notification/MedicationReminderReceiver.kt", "diaryDao()", "L4", "11.18"),
    allowed("notification/MedicationReminderScheduler.kt", "diaryDao()", "L4", "11.18"),

    allowed("sync/SyncViewModel.kt", "ee.nano.sync.SyncService", "L1 L2", "11.24"),

    allowed("domain/enum/OieSeverity.kt", "ee.nano.ui.theme.*", "L3", "11.43"),
    allowed("domain/enum/OieSeverity.kt", "androidx.compose.ui.graphics.Color", "L3", "11.43"),

    allowed("domain/model/DependentPerson.kt", "androidx.compose.ui.graphics.Color", "L3", "kept"),
    allowed("domain/model/LinkedChild.kt", "androidx.compose.ui.graphics.Color", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.Icons", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.Air", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.AutoGraph", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.CalendarMonth", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.LocalFlorist", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.filled.Settings", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.Air", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.AutoGraph", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.CalendarMonth", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.LocalFlorist", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.material.icons.outlined.Settings", "L3", "kept"),
    allowed("domain/enum/NavSection.kt", "androidx.compose.ui.graphics.vector.ImageVector", "L3", "kept"),
)
