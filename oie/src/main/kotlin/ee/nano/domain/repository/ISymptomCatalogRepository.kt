package ee.nano.domain.repository

import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.SymptomRecord
import kotlinx.coroutines.flow.Flow

interface ISymptomCatalogRepository {
    fun getAllSymptoms(): Flow<List<SymptomRecord>>

    suspend fun getAllSymptomsOnce(): List<SymptomRecord>

    suspend fun insertSymptom(symptom: SymptomRecord): Long

    suspend fun updateSymptom(record: SymptomRecord)

    suspend fun deleteSymptomWithJunctions(record: SymptomRecord)

    fun getAllCustomIcons(): Flow<List<CustomIcon>>

    suspend fun insertCustomIcon(icon: CustomIcon): Long
}
