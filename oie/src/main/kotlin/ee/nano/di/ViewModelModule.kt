package ee.nano.di

import ee.nano.app.DatabaseGateViewModel
import ee.nano.domain.usecase.BuildPersonExportBlockUseCase
import ee.nano.domain.usecase.ChangeQuickMarkUseCase
import ee.nano.domain.usecase.DeleteDiaryEntryUseCase
import ee.nano.domain.usecase.DeleteMedicationCourseUseCase
import ee.nano.domain.usecase.DeleteMedicationRecordUseCase
import ee.nano.domain.usecase.DeleteTakenLogsInRangeUseCase
import ee.nano.domain.usecase.EditDayMarkUseCase
import ee.nano.domain.usecase.EditSymptomCatalogUseCase
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.domain.usecase.LoadForecastMarkOverlaysUseCase
import ee.nano.domain.usecase.LoadMeasuredOieUseCase
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationRecordUseCase
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import ee.nano.sync.SyncViewModel
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.EffectivenessTimelineViewModel
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.forecast.OieForecastViewModel
import ee.nano.ui.navigation.AppViewModel
import ee.nano.ui.oie.OieViewModel
import ee.nano.ui.settings.ProfileEditorViewModel
import ee.nano.ui.settings.SettingsViewModel
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val viewModelModule = module {

    viewModelOf(::OieViewModel)

    single {
        val clock = get<IClock>()
        LoadMeasuredOieUseCase(repository = get(), today = { DateUtils.today(clock) })
    }

    viewModelOf(::OieForecastViewModel)

    viewModel {
        val clock = get<IClock>()
        CalendarViewModel(
            diaryEntries = get(), symptomCatalog = get(), dayMarks = get(), medications = get(), oieRepo = get(),
            reminderScheduler = get(), saveDiaryEntry = get(), toggleDayMark = get(), saveMedicationCourse = get(),
            markTaken = get(), updateMedicationEntry = get(), deleteMedicationCourse = get(), saveMedicationRecord = get(),
            deleteMedicationRecord = get(), deleteTakenLogsInRange = get(), editDayMark = get(), changeQuickMark = get(),
            deleteDiaryEntry = get(), editSymptomCatalog = get(), remoteWrites = get(), profileStore = get(), contextRepo = get(), syncAuth = get(),
            ownRemoteData = get(), linkedChildrenData = get(), dependentsData = get(),
            listenerSettlement = get(), diaryWrites = get(), clock = clock, todayProvider = { DateUtils.today(clock) },
            savedState = get()
        )
    }

    factoryOf(::SaveDiaryEntryUseCase)

    factoryOf(::ToggleDayMarkUseCase)

    factoryOf(::SaveMedicationCourseUseCase)

    factoryOf(::MarkMedicationTakenUseCase)

    factoryOf(::UpdateMedicationEntryUseCase)

    factoryOf(::DeleteMedicationCourseUseCase)

    factoryOf(::SaveMedicationRecordUseCase)

    factoryOf(::DeleteMedicationRecordUseCase)

    factoryOf(::DeleteTakenLogsInRangeUseCase)

    factoryOf(::EditDayMarkUseCase)

    factoryOf(::ChangeQuickMarkUseCase)

    factoryOf(::DeleteDiaryEntryUseCase)

    factoryOf(::EditSymptomCatalogUseCase)

    factoryOf(::SyncMedicationStatusesUseCase)

    factoryOf(::UpdateMeasuredDateUseCase)

    viewModelOf(::AnalysisDataViewModel)

    factoryOf(::BuildPersonExportBlockUseCase)

    viewModelOf(::CorrelationViewModel)

    factoryOf(::GetEffectivenessTimelineUseCase)

    factory { GetMergedOieDataUseCase(oieRepo = get(), forecastRepo = get(), clock = get()) }

    factoryOf(::ExportCsvUseCase)

    viewModelOf(::SyncViewModel)

    factoryOf(::LoadForecastMarkOverlaysUseCase)

    viewModelOf(::EffectivenessTimelineViewModel)

    viewModelOf(::AppViewModel)

    viewModelOf(::SettingsViewModel)

    viewModelOf(::ProfileEditorViewModel)

    viewModelOf(::DatabaseGateViewModel)
}
