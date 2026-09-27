package ee.nano.ui.oie

import android.util.Log
import ee.nano.data.local.DiaryDao
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ee.nano.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OieViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @Test
    fun `fetchOieData includes placeholders for today or future`() = runTest {
        val today = DateUtils.today()
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)

        val rawData = listOf(
            OieMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            OieMeasurement(measured = "${yesterday} 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44),
            OieMeasurement(measured = "${today} 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44)
        )

        val repository = FakeOieRepository(rawData)
        val viewModel = OieViewModel(repository, FakeDiaryDao(), FakeUserProfileRepository())

        viewModel.fetchOieData()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is OieUiState.Success)
        state as OieUiState.Success

        assertEquals(dayBefore, state.lastMeasuredDate)
    }

    @Test
    fun `fetchOieData includes Ei tuvastatud for past dates`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)
        
        val rawData = listOf(
            OieMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            OieMeasurement(measured = "${yesterday} 01:00:00", value = "Ei tuvastatud", station = 23, indicator = 44)
        )
        
        val repository = FakeOieRepository(rawData)
        val viewModel = OieViewModel(repository, FakeDiaryDao(), FakeUserProfileRepository())
        
        viewModel.fetchOieData()
        advanceUntilIdle()
        
        val state = viewModel.uiState.value as OieUiState.Success
        
        assertEquals(dayBefore, state.lastMeasuredDate)
    }

    @Test
    fun `a failed load shows the error state and logs the cause instead of carrying it`() = runTest {
        val failure = IllegalStateException("socket closed at ohuseire")
        val repository = object : IOieRepository {
            override suspend fun getOieData(range: String, station: OieStation): List<OieMeasurement> = throw failure
            override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation): List<OieMeasurement> = throw failure
            override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation): List<OieMeasurement> = throw failure
        }
        mockkStatic(Log::class)
        try {
            every { Log.w(any(), any<String>(), any()) } returns 0
            val viewModel = OieViewModel(repository, FakeDiaryDao(), FakeUserProfileRepository())

            viewModel.fetchOieData()
            advanceUntilIdle()

            assertEquals(OieUiState.Error, viewModel.uiState.value)
            verify { Log.w(any(), any<String>(), failure) }
        } finally {
            unmockkStatic(Log::class)
        }
    }

    @Test
    fun `fetchOieData treats 0 as a measurement for identifying latest day`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)
        
        val rawData = listOf(
            OieMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            OieMeasurement(measured = "${yesterday} 01:00:00", value = "0", station = 23, indicator = 44)
        )
        
        val repository = FakeOieRepository(rawData)
        val viewModel = OieViewModel(repository, FakeDiaryDao(), FakeUserProfileRepository())
        
        viewModel.fetchOieData()
        advanceUntilIdle()
        
        val state = viewModel.uiState.value as OieUiState.Success
        
        assertEquals(dayBefore, state.lastMeasuredDate)
    }

    @Test
    fun `fetchOieData includes intermediate zero measurements`() = runTest {
        val today = DateUtils.today()
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)

        val rawData = listOf(
            OieMeasurement(measured = "${dayBefore} 01:00:00", value = "10", station = 23, indicator = 44),
            OieMeasurement(measured = "${yesterday} 01:00:00", value = "0", station = 23, indicator = 44),
            OieMeasurement(measured = "${today} 01:00:00", value = "5", station = 23, indicator = 44)
        )

        val repository = FakeOieRepository(rawData)
        val viewModel = OieViewModel(repository, FakeDiaryDao(), FakeUserProfileRepository())

        viewModel.fetchOieData()
        advanceUntilIdle()

        val state = viewModel.uiState.value as OieUiState.Success

        assertEquals(today, state.lastMeasuredDate)
        assertEquals(3, state.measurements.groupBy { it.measured.take(10) }.size)
    }

    @Test
    fun `fetchOieData snaps to last measured date for 7 days preset`() = runTest {
        val today = DateUtils.today()
        val lastMeasured = DateUtils.addDays(today, -5)
        
        val rawData = (0..20).map { offset ->
            val date = DateUtils.addDays(today, -offset)
            val value = if (date <= lastMeasured) "10" else " "
            OieMeasurement(measured = "${date} 01:00:00", value = value, station = 23, indicator = 44)
        }
        
        val repository = FakeOieRepository(rawData)
        val viewModel = OieViewModel(repository, FakeDiaryDao(), FakeUserProfileRepository())
        
        viewModel.selectPreset(ee.nano.domain.enum.DateRangePreset.DAYS_7)
        advanceUntilIdle()
        
        val state = viewModel.uiState.value as OieUiState.Success
        
        assertEquals(7, state.measurements.size)
        assertEquals(lastMeasured, state.measurements.maxOf { it.measured.take(10) })
        
        val expectedStart = DateUtils.addDays(lastMeasured, -6)
        assertEquals(expectedStart, state.measurements.minOf { it.measured.take(10) })
        assertEquals(lastMeasured, state.lastMeasuredDate)
    }

    @Test
    fun `toggleShowSymptoms to false clears symptomsByDate`() = runTest {
        val repository = FakeOieRepository(emptyList())
        val userProfileRepository = FakeUserProfileRepository()
        val viewModel = OieViewModel(repository, FakeDiaryDao(), userProfileRepository)

        assertTrue(viewModel.showSymptoms.value)

        viewModel.toggleShowSymptoms()
        advanceUntilIdle()

        assertEquals(false, viewModel.showSymptoms.value)
        assertTrue(viewModel.symptomMarkedDates.value.isEmpty())
        assertTrue(viewModel.symptomsByDate.value.isEmpty())
    }

    @Test
    fun `setStation updates selectedStation flow and triggers data fetch with correct station`() = runTest {
        val repository = FakeOieRepository(emptyList())
        val userProfileRepository = FakeUserProfileRepository()
        val viewModel = OieViewModel(repository, FakeDiaryDao(), userProfileRepository)

        assertEquals(OieStation.TALLINN, viewModel.selectedStation.value)

        viewModel.setStation(OieStation.TARTU)
        advanceUntilIdle()

        assertEquals(OieStation.TARTU, viewModel.selectedStation.value)
        assertEquals(OieStation.TARTU, repository.lastStation)
    }


    @Test
    fun `oietolm exposes no forecast row even when the repository hands it one`() = runTest {
        val yesterday = DateUtils.daysAgo(1)
        val dayBefore = DateUtils.daysAgo(2)

        val blended = listOf(
            OieMeasurement(measured = "$dayBefore 01:00:00", value = "10", station = 23, indicator = 44, isForecast = false),
            OieMeasurement(measured = "$yesterday 01:00:00", value = "20", station = 23, indicator = 44, isForecast = false),
            OieMeasurement(measured = "$yesterday 02:00:00", value = "99", station = 23, indicator = 45, isForecast = true)
        )

        val viewModel = OieViewModel(FakeOieRepository(blended), FakeDiaryDao(), FakeUserProfileRepository())
        viewModel.fetchOieData()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state is OieUiState.Success)
        state as OieUiState.Success

        assertTrue(
            "no measurements reached the state - the assertion would be vacuous",
            state.measurements.isNotEmpty()
        )
        assertTrue(
            "Oietolm must expose no forecast row: " + state.measurements.filter { it.isForecast },
            state.measurements.none { it.isForecast }
        )
        assertTrue(
            "the forecast value must not reach the state under any flag",
            state.measurements.none { it.value == "99" }
        )
        assertTrue("the measured rows it was given must still show", state.measurements.any { it.value == "20" })
    }

    @Test
    fun `oietolm statistics are computed from measured rows only`() = runTest {
        val yesterday = DateUtils.daysAgo(1)

        val viewModel = OieViewModel(
            FakeOieRepository(
                listOf(
                    OieMeasurement(measured = "$yesterday 01:00:00", value = "10", station = 23, indicator = 44, isForecast = false),
                    OieMeasurement(measured = "$yesterday 02:00:00", value = "500", station = 23, indicator = 44, isForecast = true)
                )
            ),
            FakeDiaryDao(),
            FakeUserProfileRepository()
        )
        viewModel.fetchOieData()
        advanceUntilIdle()

        val state = viewModel.uiState.value as OieUiState.Success
        val birch = state.stats[44]
        assertTrue("indicator 44 stats missing - the assertion would be vacuous", birch != null)
        assertEquals(10f, birch!!.maxValue, 0.001f)
    }

    private class FakeOieRepository(var data: List<OieMeasurement>) : IOieRepository {
        var lastStation: OieStation? = null
        override suspend fun getOieData(range: String, station: OieStation): List<OieMeasurement> {
            lastStation = station
            return data
        }
        override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation): List<OieMeasurement> {
            lastStation = station
            return data
        }
        override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation): List<OieMeasurement> {
            lastStation = station
            return data
        }
    }

    private class FakeUserProfileRepository : IUserProfileRepository {
        override fun get() = UserProfile(selectedStation = OieStation.TALLINN.id)
        override fun save(profile: UserProfile) {}
        override fun getLanguage() = AppLanguage.ET
        override fun setLanguage(lang: AppLanguage) {}
        override fun getSelectedStation() = OieStation.TALLINN
        override fun setSelectedStation(stationId: Int) {}
        override fun isSetupComplete() = true
        override fun isGuestSession() = false
        override fun setFirebaseUid(uid: String) {}
        override fun backupForGuestSession() {}
        override fun restoreFromBackup() {}

        private val _showSymptomsFlow = MutableStateFlow(true)
        override val showSymptomsFlow: StateFlow<Boolean> = _showSymptomsFlow.asStateFlow()
        override fun getShowSymptoms(): Boolean = _showSymptomsFlow.value
        override fun setShowSymptoms(show: Boolean) { _showSymptomsFlow.value = show }

        private val personTypes = mutableMapOf<String, String>()
        override fun savePersonType(uid: String, type: String) { personTypes[uid] = type }
        override fun getPersonType(uid: String): String? = personTypes[uid]
    }

    private class FakeDiaryDao : DiaryDao {
        override suspend fun hasAnyDiaryData(targetUid: String?) = false
        override suspend fun getEntryCount(targetUid: String?) = 0
        override suspend fun getSymptomMarkCount(targetUid: String?) = 0
        override suspend fun getQuickMarkCount(targetUid: String?) = 0

        override suspend fun insertEntry(entry: ee.nano.domain.model.DiaryEntry) = 0L
        override suspend fun updateEntry(entry: ee.nano.domain.model.DiaryEntry) {}
        override suspend fun deleteEntry(entry: ee.nano.domain.model.DiaryEntry) {}
        override suspend fun getEntriesForDate(date: String, targetUid: String?) = emptyList<ee.nano.domain.model.DiaryEntry>()
        override suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?) = emptyList<String>()
        override suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.DiaryEntry>()
        override suspend fun insertSymptom(symptom: ee.nano.domain.model.SymptomRecord) = 0L
        override suspend fun updateSymptom(record: ee.nano.domain.model.SymptomRecord) {}
        override suspend fun deleteSymptom(record: ee.nano.domain.model.SymptomRecord) {}
        override suspend fun deleteDiarySymptomsBySymptomId(symptomId: Long) {}
        override fun getAllSymptoms(): Flow<List<ee.nano.domain.model.SymptomRecord>> = flowOf(emptyList())
        override suspend fun getAllSymptomsOnce() = emptyList<ee.nano.domain.model.SymptomRecord>()
        override suspend fun insertDiarySymptom(ds: ee.nano.domain.model.DiarySymptom) {}
        override suspend fun getDiarySymptomsForEntry(entryId: Long) = emptyList<ee.nano.domain.model.DiarySymptom>()
        override suspend fun deleteDiarySymptom(entryId: Long, symptomId: Long) {}
        override suspend fun deleteDiarySymptomsByEntry(entryId: Long) {}
        override suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?) = emptyList<ee.nano.domain.model.DiarySymptom>()
        override suspend fun getDatesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?) = emptyList<String>()
        override suspend fun getEntriesWithSymptomsInRange(symptomIds: List<Long>, startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.DiaryEntry>()
        override suspend fun insertAllergen(allergen: ee.nano.domain.model.AllergenEntry) = 0L
        override suspend fun deleteAllergen(allergen: ee.nano.domain.model.AllergenEntry) {}
        override suspend fun getAllergensForEntryOnce(entryId: Long) = emptyList<ee.nano.domain.model.AllergenEntry>()
        override suspend fun deleteAllergensByEntry(entryId: Long) {}
        override suspend fun getAllergensInRange(start: String, end: String, targetUid: String?) = emptyList<ee.nano.domain.model.AllergenEntry>()
        override suspend fun insertQuickMark(mark: ee.nano.domain.model.QuickMark) = 0L
        override suspend fun deleteQuickMark(mark: ee.nano.domain.model.QuickMark) {}
        override suspend fun updateQuickMark(mark: ee.nano.domain.model.QuickMark): Int = 1
        override suspend fun getQuickMarksForDate(date: String, targetUid: String?) = emptyList<ee.nano.domain.model.QuickMark>()
        override suspend fun getQuickMarksForMonth(yearMonth: String, targetUid: String?) = emptyList<ee.nano.domain.model.QuickMark>()
        override suspend fun getQuickMarksInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.QuickMark>()
        override suspend fun insertCustomIcon(icon: ee.nano.domain.model.CustomIcon) = 0L
        override fun getAllCustomIcons(): Flow<List<ee.nano.domain.model.CustomIcon>> = flowOf(emptyList())
        override suspend fun getAllCustomIconsOnce() = emptyList<ee.nano.domain.model.CustomIcon>()
        override suspend fun insertSymptomMark(mark: ee.nano.domain.model.SymptomMark) = 0L
        override suspend fun deleteSymptomMark(mark: ee.nano.domain.model.SymptomMark) {}
        override suspend fun updateSymptomMark(mark: ee.nano.domain.model.SymptomMark) {}
        override suspend fun getSymptomMarkForDate(date: String, targetUid: String?) = null
        override suspend fun getMarkedDatesForMonth(yearMonth: String, targetUid: String?) = emptyList<String>()
        override suspend fun getSymptomMarksInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.SymptomMark>()
        override suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<String>()
        override suspend fun insertMedication(medication: ee.nano.domain.model.MedicationRecord) = 0L
        override suspend fun updateMedication(medication: ee.nano.domain.model.MedicationRecord) {}
        override suspend fun deleteMedication(medication: ee.nano.domain.model.MedicationRecord) {}
        override fun getAllMedications(targetUid: String?): Flow<List<ee.nano.domain.model.MedicationRecord>> = flowOf(emptyList())
        override suspend fun getAllMedicationsOnce(targetUid: String?) = emptyList<ee.nano.domain.model.MedicationRecord>()
        override suspend fun getAllMedicationsUnfilteredOnce() = emptyList<ee.nano.domain.model.MedicationRecord>()
        override suspend fun getMedicationByName(name: String, targetUid: String?) = null
        override suspend fun getMedicationRecord(id: Long): ee.nano.domain.model.MedicationRecord? = null
        override suspend fun insertMedicationEntry(entry: ee.nano.domain.model.MedicationEntry) = 0L
        override suspend fun updateMedicationEntry(entry: ee.nano.domain.model.MedicationEntry) {}
        override suspend fun deleteMedicationEntry(entry: ee.nano.domain.model.MedicationEntry) {}
        override suspend fun getMedicationEntriesInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationEntry>()
        override suspend fun getMedicationEntriesForDate(date: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationEntry>()
        override suspend fun getActiveMedicationEntries() = emptyList<ee.nano.domain.model.MedicationEntry>()
        override suspend fun getMedicationEntriesForMonthOwn(startDate: String, endDate: String) = emptyList<ee.nano.domain.model.MedicationEntry>()
        override suspend fun getMedicationEntriesForMonthTarget(startDate: String, endDate: String, targetUid: String) = emptyList<ee.nano.domain.model.MedicationEntry>()
        override suspend fun deleteMedicationEntryById(id: Long) {}
        override suspend fun getActiveMedicationEntriesOwn() = emptyList<ee.nano.domain.model.MedicationEntry>()
        override suspend fun getActiveMedicationEntriesTarget(targetUid: String) = emptyList<ee.nano.domain.model.MedicationEntry>()
        override suspend fun getAllMedicationEntriesOwn() = emptyList<ee.nano.domain.model.MedicationEntry>()
        override suspend fun getAllMedicationEntriesTarget(targetUid: String) = emptyList<ee.nano.domain.model.MedicationEntry>()
        override suspend fun insertMedicationTakenLog(log: ee.nano.domain.model.MedicationTakenLog) = 0L
        override suspend fun deleteMedicationTakenLog(log: ee.nano.domain.model.MedicationTakenLog) {}
        override suspend fun getMedicationTakenLogsForEntry(entryId: Long) = emptyList<ee.nano.domain.model.MedicationTakenLog>()
        override suspend fun getMedicationTakenLogForDate(entryId: Long, date: String, targetUid: String?) = null
        override suspend fun getMedicationTakenLogsForDate(date: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationTakenLog>()
        override suspend fun getMedicationTakenLogsInRange(startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationTakenLog>()
        override suspend fun getMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?) = emptyList<ee.nano.domain.model.MedicationTakenLog>()
        override suspend fun getMedicationEntry(id: Long) = null
        override suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?) = null
        override suspend fun getMedicationEntryByRemoteId(remoteId: Long): ee.nano.domain.model.MedicationEntry? = null
        override suspend fun getMedicationEntryByRemoteIdAndTarget(remoteId: Long, targetUid: String?): ee.nano.domain.model.MedicationEntry? = null
        override suspend fun getMedicationEntryByFlexibleId(id: Long, targetUid: String?): ee.nano.domain.model.MedicationEntry? = null
        override suspend fun updateMedicationStatus(id: Long, status: ee.nano.domain.enum.MedicationStatus) {}
        override suspend fun getEntriesToComplete(today: String) = emptyList<Long>()
        override suspend fun markEntriesCompleted(ids: List<Long>) {}
        override suspend fun activatePlannedEntries(today: String) {}
        override suspend fun syncMedicationStatuses(today: String) = emptyList<Long>()

        override suspend fun deleteAllDiaryEntries() {}
        override suspend fun deleteAllQuickMarks() {}
        override suspend fun deleteAllSymptomMarks() {}
        override suspend fun deleteMedicationTakenLogsForTarget(targetUid: String) {}
        override suspend fun deleteMedicationEntriesForTarget(targetUid: String) {}
        override suspend fun deleteCustomMedicationRecordsForTarget(targetUid: String) {}
        override suspend fun deleteDiaryEntriesForTarget(targetUid: String) {}
        override suspend fun deleteQuickMarksForTarget(targetUid: String) {}
        override suspend fun deleteSymptomMarksForTarget(targetUid: String) {}
        override suspend fun deleteAllMedicationEntries() {}
        override suspend fun deleteAllMedicationTakenLogs() {}
        override suspend fun deleteAllCustomIcons() {}
        override suspend fun deleteCustomSymptomRecords() {}
        override suspend fun deleteCustomMedicationRecords() {}
    }
}
