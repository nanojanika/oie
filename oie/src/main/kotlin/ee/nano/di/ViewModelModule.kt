package ee.nano.di

import android.app.Application
import ee.nano.sync.AuthViewModel
import ee.nano.sync.SyncViewModel
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.forecast.OieForecastViewModel
import ee.nano.ui.oie.OieViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module

val viewModelModule = module {
    viewModel { OieViewModel(get(), get(), get()) }
    viewModel { OieForecastViewModel(get(), get()) }
    viewModel { CalendarViewModel(get(), get(), androidContext() as Application) }
    viewModel { AnalysisDataViewModel(get(), get(), get()) }
    viewModel { CorrelationViewModel(get(), get(), get()) }
    viewModel { SyncViewModel(get(), androidContext() as Application) }
    viewModel { AuthViewModel(get()) }
}
