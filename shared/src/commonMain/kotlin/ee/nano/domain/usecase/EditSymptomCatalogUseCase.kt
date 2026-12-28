package ee.nano.domain.usecase

import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.ISymptomCatalogRepository

class EditSymptomCatalogUseCase(
    private val symptomCatalog: ISymptomCatalogRepository,
) {

    suspend fun addCustomSymptom(nameEt: String, icon: String) {
        symptomCatalog.insertSymptom(SymptomRecord(nameEt = nameEt, icon = icon, isCustom = true))
    }

    suspend fun update(record: SymptomRecord) {
        symptomCatalog.updateSymptom(record)
    }

    suspend fun delete(record: SymptomRecord) {
        symptomCatalog.deleteSymptomWithJunctions(record)
    }
}
