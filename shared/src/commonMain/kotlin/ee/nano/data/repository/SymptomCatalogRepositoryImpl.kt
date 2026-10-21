package ee.nano.data.repository

import ee.nano.data.local.SymptomDao
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.ISymptomCatalogRepository
import kotlinx.coroutines.flow.Flow

class SymptomCatalogRepositoryImpl(private val dao: SymptomDao) : ISymptomCatalogRepository {
    override fun getAllSymptoms(): Flow<List<SymptomRecord>> = dao.getAllSymptoms()
    override suspend fun getAllSymptomsOnce(): List<SymptomRecord> = dao.getAllSymptomsOnce()
    override suspend fun insertSymptom(symptom: SymptomRecord): Long = dao.insertSymptom(symptom)
    override suspend fun updateSymptom(record: SymptomRecord) {
        dao.updateSymptom(record)
    }
    override suspend fun deleteSymptomWithJunctions(record: SymptomRecord) = dao.deleteSymptomWithJunctions(record)
    override fun getAllCustomIcons(): Flow<List<CustomIcon>> = dao.getAllCustomIcons()
    override suspend fun insertCustomIcon(icon: CustomIcon): Long = dao.insertCustomIcon(icon)
}
