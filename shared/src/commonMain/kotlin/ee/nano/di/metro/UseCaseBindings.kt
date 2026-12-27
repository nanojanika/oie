package ee.nano.di.metro

import ee.nano.domain.usecase.ObservePersonCoursesUseCase
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IMedicationCatalog
import ee.nano.domain.repository.IMedicationCourses
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.usecase.BuildPersonExportBlockUseCase
import ee.nano.domain.usecase.ChangeQuickMarkUseCase
import ee.nano.domain.usecase.DayWriteLocks
import ee.nano.domain.usecase.DeleteDiaryEntryUseCase
import ee.nano.domain.usecase.DeleteMedicationCourseUseCase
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
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.domain.usecase.RestoreMedicationCourseUseCase
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationRecordUseCase
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import ee.nano.util.DateUtils
import ee.nano.util.IClock

@Suppress("TooManyFunctions", "LongParameterList")
@BindingContainer
@ContributesTo(AppScope::class)
object UseCaseBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideLoadMeasuredPollen(repository: IPollenRepository, clock: IClock): LoadMeasuredPollenUseCase =
        LoadMeasuredPollenUseCase(repository = repository, today = { DateUtils.today(clock) })

    @Provides
    fun provideSaveDiaryEntry(
        diaryEntries: IDiaryEntryRepository,
        symptomCatalog: ISymptomCatalogRepository,
        remoteWrites: RemoteWriteRouter,
        cleanupFlush: RemoteCleanupFlush,
        dayLocks: DayWriteLocks,
        clock: IClock,
    ): SaveDiaryEntryUseCase = SaveDiaryEntryUseCase(diaryEntries, symptomCatalog, remoteWrites, cleanupFlush, dayLocks, clock)

    @Provides
    fun provideToggleDayMark(
        dayMarks: IDayMarkRepository,
        remoteWrites: RemoteWriteRouter,
        dayLocks: DayWriteLocks,
        clock: IClock,
    ): ToggleDayMarkUseCase = ToggleDayMarkUseCase(dayMarks, remoteWrites, dayLocks, clock)

    @Provides
    fun provideSaveMedicationCourse(
        medications: IMedicationRepository,
        reminderScheduler: IMedicationReminderScheduler,
        remoteWrites: RemoteWriteRouter,
        clock: IClock,
    ): SaveMedicationCourseUseCase = SaveMedicationCourseUseCase(medications, reminderScheduler, remoteWrites, clock)

    @Provides
    fun provideMarkMedicationTaken(
        medications: IMedicationRepository,
        remoteWrites: RemoteWriteRouter,
        clock: IClock,
    ): MarkMedicationTakenUseCase = MarkMedicationTakenUseCase(medications, remoteWrites, clock)

    @Provides
    fun provideUpdateMedicationEntry(
        medications: IMedicationRepository,
        reminderScheduler: IMedicationReminderScheduler,
        remoteWrites: RemoteWriteRouter,
    ): UpdateMedicationEntryUseCase = UpdateMedicationEntryUseCase(medications, reminderScheduler, remoteWrites)

    @Provides
    fun provideDeleteMedicationCourse(
        medications: IMedicationRepository,
        reminderScheduler: IMedicationReminderScheduler,
        remoteWrites: RemoteWriteRouter,
    ): DeleteMedicationCourseUseCase = DeleteMedicationCourseUseCase(medications, reminderScheduler, remoteWrites)

    @Provides
    fun provideRestoreMedicationCourse(
        medications: IMedicationRepository,
        reminderScheduler: IMedicationReminderScheduler,
        remoteWrites: RemoteWriteRouter,
    ): RestoreMedicationCourseUseCase = RestoreMedicationCourseUseCase(medications, reminderScheduler, remoteWrites)

    @Provides
    fun provideSaveMedicationRecord(
        catalog: IMedicationCatalog,
        remoteWrites: RemoteWriteRouter,
        clock: IClock,
    ): SaveMedicationRecordUseCase = SaveMedicationRecordUseCase(catalog, remoteWrites, clock)

    @Provides
    fun provideDeleteMedicationRecord(
        medications: IMedicationRepository,
        reminderScheduler: IMedicationReminderScheduler,
        remoteWrites: RemoteWriteRouter,
    ): DeleteMedicationRecordUseCase = DeleteMedicationRecordUseCase(medications, reminderScheduler, remoteWrites)

    @Provides
    fun provideDeleteTakenLogsInRange(
        medications: IMedicationRepository,
        remoteWrites: RemoteWriteRouter,
        clock: IClock,
        editCourse: UpdateMedicationEntryUseCase,
    ): DeleteTakenLogsInRangeUseCase = DeleteTakenLogsInRangeUseCase(medications, remoteWrites, clock, editCourse)

    @Provides
    fun provideEditDayMark(
        dayMarks: IDayMarkRepository,
        remoteWrites: RemoteWriteRouter,
        dayLocks: DayWriteLocks,
        clock: IClock,
    ): EditDayMarkUseCase = EditDayMarkUseCase(dayMarks, remoteWrites, dayLocks, clock)

    @Provides
    fun provideChangeQuickMark(
        dayMarks: IDayMarkRepository,
        remoteWrites: RemoteWriteRouter,
        clock: IClock,
    ): ChangeQuickMarkUseCase = ChangeQuickMarkUseCase(dayMarks, remoteWrites, clock)

    @Provides
    fun provideDeleteDiaryEntry(diaryEntries: IDiaryEntryRepository, remoteWrites: RemoteWriteRouter): DeleteDiaryEntryUseCase =
        DeleteDiaryEntryUseCase(diaryEntries, remoteWrites)

    @Provides
    fun provideEditSymptomCatalog(symptomCatalog: ISymptomCatalogRepository): EditSymptomCatalogUseCase =
        EditSymptomCatalogUseCase(symptomCatalog)

    @Provides
    fun provideSyncMedicationStatuses(
        medications: IMedicationCourses,
        reminderScheduler: IMedicationReminderScheduler,
        remoteWrites: RemoteWriteRouter,
    ): SyncMedicationStatusesUseCase = SyncMedicationStatusesUseCase(medications, reminderScheduler, remoteWrites)

    @Provides
    fun provideUpdateMeasuredDate(contextRepo: ISelectedContextRepository): UpdateMeasuredDateUseCase =
        UpdateMeasuredDateUseCase(contextRepo)

    @Provides
    fun provideBuildPersonExportBlock(
        reader: PersonRecordsReader,
        symptomCatalog: ISymptomCatalogRepository,
        profileStore: IUserProfileRepository,
        personCache: IPersonCacheRepository,
        linkedChildrenData: LinkedChildrenData,
        dependentsData: DependentsData,
        clock: IClock,
    ): BuildPersonExportBlockUseCase =
        BuildPersonExportBlockUseCase(reader, symptomCatalog, profileStore, personCache, linkedChildrenData, dependentsData, clock)

    @Provides
    fun provideGetEffectivenessTimeline(
        pollenRepository: IPollenRepository,
        evidenceRepository: IEffectivenessEvidenceRepository,
    ): GetEffectivenessTimelineUseCase = GetEffectivenessTimelineUseCase(pollenRepository, evidenceRepository)

    @Provides
    fun provideGetMergedPollenData(
        pollenRepo: IPollenRepository,
        forecastRepo: IPollenForecastRepository,
        clock: IClock,
    ): GetMergedPollenDataUseCase = GetMergedPollenDataUseCase(pollenRepo, forecastRepo, clock)

    @Provides
    fun provideLoadForecastMarkOverlays(
        diaryEntries: IDiaryEntryRepository,
        symptomCatalog: ISymptomCatalogRepository,
        dayMarks: IDayMarkRepository,
        medications: IMedicationRepository,
        ownRemoteData: OwnRemoteData,
        linkedChildrenData: LinkedChildrenData,
        dependentsData: DependentsData,
        clock: IClock,
    ): LoadForecastMarkOverlaysUseCase = LoadForecastMarkOverlaysUseCase(
        diaryEntries, symptomCatalog, dayMarks, medications, ownRemoteData, linkedChildrenData, dependentsData, clock,
    )

    @Provides
    fun provideObservePersonCourses(
        medications: IMedicationRepository,
        contextRepo: ISelectedContextRepository,
        ownRemoteData: OwnRemoteData,
        linkedChildrenData: LinkedChildrenData,
        dependentsData: DependentsData,
        clock: IClock,
    ): ObservePersonCoursesUseCase = ObservePersonCoursesUseCase(
        medications, contextRepo, ownRemoteData, linkedChildrenData, dependentsData, clock,
    )

    @Provides
    fun provideExportCsv(): ExportCsvUseCase = ExportCsvUseCase()
}
