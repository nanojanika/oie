package ee.nano.di.metro

import ee.nano.domain.usecase.ObservePersonCoursesUseCase
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.IntoMap
import dev.zacsweers.metro.Provides
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import ee.nano.app.DatabaseGateViewModel
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.domain.repository.ICsvFileWriter
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingExportFileStore
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.BuildPersonExportBlockUseCase
import ee.nano.domain.usecase.DeleteDiaryEntryUseCase
import ee.nano.domain.usecase.DeleteMedicationCourseUseCase
import ee.nano.domain.usecase.RestoreMedicationCourseUseCase
import ee.nano.domain.usecase.DeleteMedicationRecordUseCase
import ee.nano.domain.usecase.DeleteTakenLogsInRangeUseCase
import ee.nano.domain.usecase.EditDayMarkUseCase
import ee.nano.domain.usecase.EditSymptomCatalogUseCase
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.domain.usecase.LoadForecastMarkOverlaysUseCase
import ee.nano.domain.usecase.LoadMeasuredPollenUseCase
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationRecordUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import ee.nano.domain.repository.MedicationChangeSignal
import ee.nano.sync.SyncViewModel
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.EffectivenessTimelineViewModel
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.forecast.PollenForecastViewModel
import ee.nano.ui.navigation.AppViewModel
import ee.nano.ui.pollen.PollenViewModel
import ee.nano.ui.settings.ProfileEditorViewModel
import ee.nano.ui.settings.SettingsViewModel
import ee.nano.util.DateUtils
import ee.nano.util.IClock

@Suppress("LongParameterList")
@BindingContainer
@ContributesTo(AppScope::class)
object ViewModelBindings {
    @Provides
    @IntoMap
    @ViewModelKey(CorrelationViewModel::class)
    fun provideCorrelationViewModel(
        diaryEntries: IDiaryEntryRepository,
        symptomCatalog: ISymptomCatalogRepository,
        dayMarks: IDayMarkRepository,
        medications: IMedicationRepository,
        getMergedPollenData: GetMergedPollenDataUseCase,
        contextRepo: ISelectedContextRepository,
        ownRemoteData: OwnRemoteData,
        linkedChildrenData: LinkedChildrenData,
        dependentsData: DependentsData,
        analysisRunner: IAnalysisRunner,
        clock: IClock,
    ): ViewModel = CorrelationViewModel(
        diaryEntries,
        symptomCatalog,
        dayMarks,
        medications,
        getMergedPollenData,
        contextRepo,
        ownRemoteData,
        linkedChildrenData,
        dependentsData,
        analysisRunner,
        clock,
    )

    @Provides
    @IntoMap
    @ViewModelKey(EffectivenessTimelineViewModel::class)
    fun provideEffectivenessTimelineViewModel(
        getEffectivenessTimelineUseCase: GetEffectivenessTimelineUseCase,
        contextRepo: ISelectedContextRepository,
        analysisRunner: IAnalysisRunner,
    ): ViewModel = EffectivenessTimelineViewModel(getEffectivenessTimelineUseCase, contextRepo, analysisRunner)

    @Provides
    @IntoMap
    @ViewModelKey(AppViewModel::class)
    fun provideAppViewModel(
        profiles: IUserProfileRepository,
        relationsState: RelationsState,
        relationCommands: RelationCommands,
        accountCommands: AccountCommands,
        clock: IClock,
    ): ViewModel = AppViewModel(profiles, relationsState, relationCommands, accountCommands, clock)

    @Provides
    @IntoMap
    @ViewModelKey(SettingsViewModel::class)
    fun provideSettingsViewModel(
        profiles: IUserProfileRepository,
        contextRepo: ISelectedContextRepository,
        syncAuth: SyncAuthState,
        linkedChildrenData: LinkedChildrenData,
        linkedParentsData: LinkedParentsData,
        dependentsData: DependentsData,
        relationsState: RelationsState,
        relationCommands: RelationCommands,
        accountCommands: AccountCommands,
    ): ViewModel = SettingsViewModel(
        profiles,
        contextRepo,
        syncAuth,
        linkedChildrenData,
        linkedParentsData,
        dependentsData,
        relationsState,
        relationCommands,
        accountCommands,
    )

    @Provides
    @IntoMap
    @ViewModelKey(ProfileEditorViewModel::class)
    fun provideProfileEditorViewModel(
        profiles: IUserProfileRepository,
        contextRepo: ISelectedContextRepository,
        syncAuth: SyncAuthState,
        ownRemoteData: OwnRemoteData,
        linkedParentsData: LinkedParentsData,
        listenerSettlement: ListenerSettlement,
        relationsState: RelationsState,
        relationCommands: RelationCommands,
        accountCommands: AccountCommands,
    ): ViewModel = ProfileEditorViewModel(
        profiles,
        contextRepo,
        syncAuth,
        ownRemoteData,
        linkedParentsData,
        listenerSettlement,
        relationsState,
        relationCommands,
        accountCommands,
    )

    @Provides
    @IntoMap
    @ViewModelKey(DatabaseGateViewModel::class)
    fun provideDatabaseGateViewModel(opener: IDiaryDatabaseOpener): ViewModel = DatabaseGateViewModel(opener)
}

@Suppress("LongParameterList")
@Inject
@ViewModelAssistedFactoryKey(PollenViewModel::class)
@ContributesIntoMap(AppScope::class)
class PollenViewModelFactory(
    private val loadMeasured: LoadMeasuredPollenUseCase,
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val profileStore: IUserProfileRepository,
    private val contextRepo: ISelectedContextRepository,
    private val updateMeasuredDate: UpdateMeasuredDateUseCase,
    private val observePersonCourses: ObservePersonCoursesUseCase,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
) : ViewModelAssistedFactory {
    override fun create(extras: CreationExtras): PollenViewModel = PollenViewModel(
        loadMeasured,
        diaryEntries,
        symptomCatalog,
        dayMarks,
        medications,
        profileStore,
        contextRepo,
        updateMeasuredDate,
        observePersonCourses,
        ownRemoteData,
        linkedChildrenData,
        dependentsData,
        extras.createSavedStateHandle(),
    )
}

@Suppress("LongParameterList")
@Inject
@ViewModelAssistedFactoryKey(PollenForecastViewModel::class)
@ContributesIntoMap(AppScope::class)
class PollenForecastViewModelFactory(
    private val repository: IPollenForecastRepository,
    private val profileRepository: IUserProfileRepository,
    private val contextRepo: ISelectedContextRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val loadOverlays: LoadForecastMarkOverlaysUseCase,
    private val observePersonCourses: ObservePersonCoursesUseCase,
    private val clock: IClock,
) : ViewModelAssistedFactory {
    override fun create(extras: CreationExtras): PollenForecastViewModel = PollenForecastViewModel(
        repository,
        profileRepository,
        contextRepo,
        symptomCatalog,
        linkedChildrenData,
        dependentsData,
        loadOverlays,
        observePersonCourses,
        extras.createSavedStateHandle(),
        clock,
    )
}

@Suppress("LongParameterList")
@Inject
@ViewModelAssistedFactoryKey(AnalysisDataViewModel::class)
@ContributesIntoMap(AppScope::class)
class AnalysisDataViewModelFactory(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val profileStore: IUserProfileRepository,
    private val clock: IClock,
    private val getMergedPollenData: GetMergedPollenDataUseCase,
    private val exportCsvUseCase: ExportCsvUseCase,
    private val buildPersonExportBlock: BuildPersonExportBlockUseCase,
    private val contextRepo: ISelectedContextRepository,
    private val observePersonCourses: ObservePersonCoursesUseCase,
    private val pendingExports: IPendingExportFileStore,
    private val csvFiles: ICsvFileWriter,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val syncAuth: SyncAuthState,
    private val listenerSettlement: ListenerSettlement,
) : ViewModelAssistedFactory {
    override fun create(extras: CreationExtras): AnalysisDataViewModel = AnalysisDataViewModel(
        diaryEntries,
        symptomCatalog,
        dayMarks,
        medications,
        profileStore,
        clock,
        getMergedPollenData,
        exportCsvUseCase,
        buildPersonExportBlock,
        contextRepo,
        observePersonCourses,
        pendingExports,
        csvFiles,
        ownRemoteData,
        linkedChildrenData,
        dependentsData,
        syncAuth,
        listenerSettlement,
        extras.createSavedStateHandle(),
    )
}

@Suppress("LongParameterList")
@Inject
@ViewModelAssistedFactoryKey(SyncViewModel::class)
@ContributesIntoMap(AppScope::class)
class SyncViewModelFactory(
    private val profileStore: IUserProfileRepository,
    private val personCache: IPersonCacheRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val contextRepo: ISelectedContextRepository,
    private val syncAuth: SyncAuthState,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val linkedParentsData: LinkedParentsData,
    private val listenerSettlement: ListenerSettlement,
    private val diaryWrites: DiaryRemoteWrites,
    private val writes: RemoteWriteRouter,
    private val updateMeasuredDate: UpdateMeasuredDateUseCase,
    private val loadMeasured: LoadMeasuredPollenUseCase,
    private val clock: IClock,
) : ViewModelAssistedFactory {
    override fun create(extras: CreationExtras): SyncViewModel = SyncViewModel(
        profileStore,
        personCache,
        symptomCatalog,
        contextRepo,
        syncAuth,
        ownRemoteData,
        linkedChildrenData,
        dependentsData,
        linkedParentsData,
        listenerSettlement,
        diaryWrites,
        writes,
        updateMeasuredDate,
        loadMeasured,
        clock,
        extras.createSavedStateHandle(),
    )
}

@Suppress("LongParameterList")
@Inject
@ViewModelAssistedFactoryKey(CalendarViewModel::class)
@ContributesIntoMap(AppScope::class)
class CalendarViewModelFactory(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val pollenRepo: IPollenRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val saveDiaryEntry: SaveDiaryEntryUseCase,
    private val toggleDayMark: ToggleDayMarkUseCase,
    private val saveMedicationCourse: SaveMedicationCourseUseCase,
    private val markTaken: MarkMedicationTakenUseCase,
    private val updateMedicationEntry: UpdateMedicationEntryUseCase,
    private val deleteMedicationCourse: DeleteMedicationCourseUseCase,
    private val restoreMedicationCourse: RestoreMedicationCourseUseCase,
    private val saveMedicationRecord: SaveMedicationRecordUseCase,
    private val deleteMedicationRecord: DeleteMedicationRecordUseCase,
    private val deleteTakenLogsInRange: DeleteTakenLogsInRangeUseCase,
    private val editDayMark: EditDayMarkUseCase,
    private val deleteDiaryEntry: DeleteDiaryEntryUseCase,
    private val editSymptomCatalog: EditSymptomCatalogUseCase,
    private val remoteWrites: RemoteWriteRouter,
    private val profileStore: IUserProfileRepository,
    private val contextRepo: ISelectedContextRepository,
    private val syncAuth: SyncAuthState,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val linkedParentsData: LinkedParentsData,
    private val listenerSettlement: ListenerSettlement,
    private val diaryWrites: DiaryRemoteWrites,
    private val clock: IClock,
    private val medicationChanges: MedicationChangeSignal,
) : ViewModelAssistedFactory {
    override fun create(extras: CreationExtras): CalendarViewModel = CalendarViewModel(
        diaryEntries = diaryEntries,
        symptomCatalog = symptomCatalog,
        dayMarks = dayMarks,
        medications = medications,
        pollenRepo = pollenRepo,
        reminderScheduler = reminderScheduler,
        saveDiaryEntry = saveDiaryEntry,
        toggleDayMark = toggleDayMark,
        saveMedicationCourse = saveMedicationCourse,
        markTaken = markTaken,
        updateMedicationEntry = updateMedicationEntry,
        deleteMedicationCourse = deleteMedicationCourse,
        restoreMedicationCourse = restoreMedicationCourse,
        saveMedicationRecord = saveMedicationRecord,
        deleteMedicationRecord = deleteMedicationRecord,
        deleteTakenLogsInRange = deleteTakenLogsInRange,
        editDayMark = editDayMark,
        deleteDiaryEntry = deleteDiaryEntry,
        editSymptomCatalog = editSymptomCatalog,
        remoteWrites = remoteWrites,
        profileStore = profileStore,
        contextRepo = contextRepo,
        syncAuth = syncAuth,
        ownRemoteData = ownRemoteData,
        linkedChildrenData = linkedChildrenData,
        dependentsData = dependentsData,
        linkedParentsData = linkedParentsData,
        listenerSettlement = listenerSettlement,
        diaryWrites = diaryWrites,
        todayProvider = { DateUtils.today(clock) },
        savedState = extras.createSavedStateHandle(),
        medicationChanges = medicationChanges,
    )
}
