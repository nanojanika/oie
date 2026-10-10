package ee.nano.testsupport

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithRows
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import io.mockk.coEvery

internal fun IDiaryEntryRepository.answerTransactionsWithSteps(pendingCleanups: IPendingCleanupRepository? = null) {
    val repository = this
    suspend fun withRows(entry: DiaryEntry) =
        DiaryEntryWithRows(entry, repository.getDiarySymptomsForEntry(entry.id), repository.getAllergensForEntryOnce(entry.id))
    coEvery { getEntryWithRows(any()) } coAnswers { repository.getEntryById(firstArg())?.let { withRows(it) } }
    coEvery { getEntryWithRowsForDate(any(), any()) } coAnswers {
        repository.getEntriesForDate(firstArg(), secondArg()).firstOrNull()?.let { withRows(it) }
    }
    coEvery { insertEntryWithRows(any(), any(), any()) } coAnswers {
        val id = repository.insertEntry(firstArg())
        secondArg<List<DiarySymptom>>().forEach { repository.insertDiarySymptom(it.copy(diaryEntryId = id)) }
        thirdArg<List<AllergenEntry>>().forEach { repository.insertAllergen(it.copy(diaryEntryId = id)) }
        id
    }
    coEvery { updateEntryWithSymptom(any(), any()) } coAnswers {
        repository.updateEntry(firstArg())
        repository.insertDiarySymptom(secondArg())
    }
    coEvery { removeDiarySymptomOrEmptyEntry(any(), any()) } coAnswers {
        val entry = firstArg<DiaryEntry>()
        val symptomId = secondArg<Long>()
        repository.deleteDiarySymptom(entry.id, symptomId)
        val empty = repository.getDiarySymptomsForEntry(entry.id).none { it.symptomId != symptomId } &&
            repository.getAllergensForEntryOnce(entry.id).isEmpty() && entry.notes.isBlank()
        if (empty) repository.deleteEntry(entry)
        empty
    }
    coEvery { replaceEntryRowsQueuingCleanup(any(), any(), any(), any()) } coAnswers {
        repository.replaceEntryRows(firstArg(), secondArg(), thirdArg())
        checkNotNull(pendingCleanups) { "pass pendingCleanups to queue a cleanup" }.insertPendingRemoteCleanup(arg<PendingRemoteCleanup>(3))
    }
}
