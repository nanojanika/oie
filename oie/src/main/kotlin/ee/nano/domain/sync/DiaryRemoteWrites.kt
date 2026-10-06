package ee.nano.domain.sync

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SentRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface DiaryRemoteWrites {
    val writeRejected: StateFlow<Boolean>

    val uploaded: Flow<SentRecord>

    fun uploadQuickMark(uid: String, mark: QuickMark, isCorrection: Boolean = false)

    suspend fun uploadQuickMarkAwait(uid: String, mark: QuickMark)
    fun deleteQuickMarkRemote(uid: String, markId: Long)
    fun uploadSymptomMark(uid: String, mark: SymptomMark)
    fun deleteSymptomMarkRemote(uid: String, markId: Long)
    suspend fun fetchSymptomMarks(uid: String): List<SymptomMark>
    fun uploadDiaryEntry(uid: String, entry: DiaryEntry)
    fun uploadDiaryEntryFull(uid: String, entry: DiaryEntry, s: List<DiarySymptom>, a: List<AllergenEntry>, sr: List<SymptomRecord>)
    fun deleteDiaryEntryRemote(uid: String, entryId: Long)
    suspend fun uploadDiaryEntryFullAwait(uid: String, entry: DiaryEntry, s: List<DiarySymptom>, a: List<AllergenEntry>, sr: List<SymptomRecord>)
    suspend fun deleteDiaryEntryRemoteAwait(uid: String, entryId: Long)
    suspend fun uploadSymptomMarkAwait(uid: String, mark: SymptomMark)
    suspend fun deleteSymptomMarkRemoteAwait(uid: String, markId: Long)
    fun uploadDependentSymptomMark(pUid: String, dId: String, mark: SymptomMark)
    fun deleteDependentSymptomMark(pUid: String, dId: String, mId: Long)

    fun reportWriteRejected()
    fun dismissWriteRejected()
}
