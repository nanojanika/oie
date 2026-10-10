package ee.nano.di

import ee.nano.domain.usecase.BuildPersonExportBlockUseCase
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.domain.usecase.LoadForecastMarkOverlaysUseCase
import ee.nano.domain.usecase.LoadMeasuredOieUseCase
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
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
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module

val viewModelModule = module {
    viewModel {
        OieViewModel(
            get(), get(), get(), get(), get(), get(), get(), get(),
            ownRemoteData = get(), linkedChildrenData = get(), dependentsData = get(), linkedParentsData = get(), savedState = get()
        )
    }

    single { LoadMeasuredOieUseCase(get()) }

    viewModel {
        OieForecastViewModel(
            get(), get(), get(), get(), linkedChildrenData = get(), dependentsData = get(), loadOverlays = get(), savedState = get()
        )
    }

    viewModel {
        CalendarViewModel(
            get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
            profileStore = get(), contextRepo = get(), syncAuth = get(), ownRemoteData = get(),
            linkedChildrenData = get(), dependentsData = get(), linkedParentsData = get(),
            listenerSettlement = get(), diaryWrites = get(), savedState = get()
        )
    }

    factory { SaveDiaryEntryUseCase(get(), get(), get(), get(), get()) }

    factory { ToggleDayMarkUseCase(get(), get(), get()) }

    factory { SaveMedicationCourseUseCase(get(), get(), get()) }

    factory { MarkMedicationTakenUseCase(get(), get()) }

    factory { SyncMedicationStatusesUseCase(get(), get()) }

    factory { UpdateMeasuredDateUseCase(get()) }

    viewModel {
        AnalysisDataViewModel(
            get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
            ownRemoteData = get(), linkedChildrenData = get(), dependentsData = get(), linkedParentsData = get(),
            syncAuth = get(), listenerSettlement = get(), savedState = get()
        )
    }

    factory { BuildPersonExportBlockUseCase(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }

    viewModel {
        CorrelationViewModel(
            get(), get(), get(), get(), get(),
            contextRepo = get(), ownRemoteData = get(), linkedChildrenData = get(), dependentsData = get(), linkedParentsData = get()
        )
    }

    single { GetEffectivenessTimelineUseCase(get(), get()) }

    single { GetMergedOieDataUseCase(get(), get(), get()) }

    factory { ExportCsvUseCase() }

    viewModel {
        SyncViewModel(
            get(), get(), get(), get(),
            syncAuth = get(), ownRemoteData = get(), linkedChildrenData = get(), dependentsData = get(), linkedParentsData = get(),
            listenerSettlement = get(), diaryWrites = get(), writes = get(), updateMeasuredDate = get(), loadMeasured = get(), savedState = get()
        )
    }

    factory { LoadForecastMarkOverlaysUseCase(get(), get(), get(), get(), get(), get(), get(), get()) }

    viewModel { EffectivenessTimelineViewModel(get(), get()) }

    viewModel { AppViewModel(get(), relationsState = get(), relationCommands = get()) }

    viewModel { SettingsViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get()) }

    viewModel {
        ProfileEditorViewModel(
            get(), get(), syncAuth = get(), ownRemoteData = get(), linkedParentsData = get(), listenerSettlement = get(),
            relationsState = get(), relationCommands = get(), accountCommands = get()
        )
    }
}
